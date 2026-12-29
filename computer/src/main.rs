//! Sends the songs in ytcut's music folder to the Pocket app. The phone listens
//! and this side connects, so a firewall on the computer needs no opening.

mod pairing;
mod send;
mod songs;

use std::collections::HashMap;
use std::net::{SocketAddr, TcpStream, ToSocketAddrs};
use std::path::{Path, PathBuf};
use std::thread;
use std::time::{Duration, Instant};

use anyhow::{bail, Context, Result};
use clap::Parser;
use mdns_sd::{ServiceDaemon, ServiceEvent};

use pairing::Code;
use send::NotPaired;
use songs::{Checksums, Entry};

/// How often the folder is looked at.
const WATCH: Duration = Duration::from_secs(2);
/// How long to wait before trying a phone again.
const RETRY: Duration = Duration::from_secs(10);
/// A phone that went away is noticed after this long.
const PATIENCE: Duration = Duration::from_secs(60);
/// How long the phone may take in nothing before it counts as gone, out of the Wi-Fi's reach perhaps.
const STALLED: Duration = Duration::from_secs(15);

/// Send your ytcut songs to the Pocket app on your phone.
///
/// Open Pocket on the phone while this runs. The first time, scan the code that
/// it shows. It keeps running and sends new songs as you add them.
#[derive(Parser)]
#[command(version)]
struct Cli {
    /// Music folder (default: ytcut's)
    folder: Option<PathBuf>,
    /// Show the pairing code again, for another phone
    #[arg(long)]
    pair: bool,
    /// The phone's address, for networks where it is not found by itself
    #[arg(long, value_name = "ADDRESS")]
    phone: Option<String>,
    /// Send once, then stop
    #[arg(long)]
    once: bool,
    /// Run as a service: wait for pairing instead of showing the code
    #[arg(long, conflicts_with_all = ["pair", "once"])]
    background: bool,
}

fn main() -> Result<()> {
    let cli = Cli::parse();
    let folder = cli
        .folder
        .clone()
        .or_else(songs::ytcut_folder)
        .context("no music folder found; name one: pocket FOLDER")?;
    let count = songs::list(&folder)
        .with_context(|| format!("cannot read {}", folder.display()))?
        .len();
    println!("{count} songs in {}", folder.display());

    let code_file = pairing::file().context("no home folder found")?;
    let mut shown = false;
    if !cli.background {
        let saved = Code::load(&code_file);
        if saved.is_none() || cli.pair {
            let code = match saved {
                Some(code) => code,
                None => {
                    let code = Code::new()?;
                    code.save(&code_file)
                        .with_context(|| format!("cannot write {}", code_file.display()))?;
                    code
                }
            };
            show(&code);
            shown = true;
        }
    }
    println!("Open Pocket on your phone. Waiting for it...");

    let mut finder = match cli.phone {
        Some(address) => Finder::Fixed(address),
        None => Finder::search()?,
    };
    let mut checksums = Checksums::default();
    let mut before = songs::list(&folder).ok();
    let mut sent: HashMap<String, Vec<Entry>> = HashMap::new();
    let mut tried: HashMap<String, Instant> = HashMap::new();
    let mut said = String::new();

    loop {
        for gone in finder.wait(WATCH) {
            // It may come back with other songs, or none.
            sent.remove(&gone);
            tried.remove(&gone);
        }
        let now = match songs::list(&folder) {
            Ok(now) => now,
            // Unplugged, perhaps. Never read that as "no songs".
            Err(e) => {
                say(&mut said, format!("Cannot read {}: {e}", folder.display()));
                continue;
            }
        };
        // Wait until a song that is being written has settled.
        if before.replace(now.clone()).as_ref() != Some(&now) {
            continue;
        }
        let Some(code) = Code::load(&code_file) else {
            continue;
        };
        for (name, addresses) in finder.phones() {
            let recently = tried.get(&name).is_some_and(|t| t.elapsed() < RETRY);
            if sent.get(&name) == Some(&now) || recently {
                continue;
            }
            match sync(&addresses, &code, &folder, &now, &mut checksums) {
                Ok(done) => {
                    let (added, removed) = (done.added, done.removed);
                    say(
                        &mut said,
                        match (added, removed) {
                            (0, 0) => "The phone is up to date.".into(),
                            (_, 0) => format!("Sent {added}. The phone is up to date."),
                            _ => {
                                format!("Sent {added}, removed {removed}. The phone is up to date.")
                            }
                        },
                    );
                    if added + removed > 0 {
                        said.clear();
                    }
                    if cli.once {
                        return Ok(());
                    }
                    sent.insert(name, now.clone());
                }
                Err(e) => {
                    tried.insert(name, Instant::now());
                    if e.is::<NotPaired>() && !shown && !cli.background {
                        show(&code);
                        shown = true;
                    } else if !(e.is::<NotPaired>() && shown) {
                        say(&mut said, format!("Not sent: {e:#}. Trying again."));
                    }
                }
            }
        }
    }
}

fn show(code: &Code) {
    println!(
        "\nIn Pocket, tap Scan code, or type the code:\n\n{}",
        code.picture()
    );
}

/// Print a line, unless it is the one printed last.
fn say(last: &mut String, line: String) {
    if *last != line {
        println!("{line}");
        *last = line;
    }
}

fn sync(
    addresses: &[SocketAddr],
    code: &Code,
    folder: &Path,
    entries: &[Entry],
    checksums: &mut Checksums,
) -> Result<send::Done> {
    // First, because it can take minutes for a large folder, and the phone hangs up on silence.
    let songs = checksums.songs(folder, entries)?;
    let stream = connect(addresses)?;
    stream.set_read_timeout(Some(PATIENCE))?;
    stream.set_write_timeout(Some(STALLED))?;
    send::send(&stream, code, folder, &songs, |i, n, name| {
        println!("  {i} of {n}  {name}");
    })
}

fn connect(addresses: &[SocketAddr]) -> Result<TcpStream> {
    let mut last = None;
    for address in addresses {
        match TcpStream::connect_timeout(address, Duration::from_secs(3)) {
            Ok(stream) => return Ok(stream),
            Err(e) => last = Some(e),
        }
    }
    match last {
        Some(e) => Err(e).context("the phone does not answer"),
        None => bail!("the phone has no address"),
    }
}

/// Where the phones are.
enum Finder {
    Fixed(String),
    Search {
        events: mdns_sd::Receiver<ServiceEvent>,
        found: HashMap<String, Vec<SocketAddr>>,
        // Stops searching when dropped.
        _daemon: ServiceDaemon,
    },
}

impl Finder {
    fn search() -> Result<Finder> {
        let daemon = ServiceDaemon::new().context("cannot search the network")?;
        Ok(Finder::Search {
            events: daemon.browse("_pocket._tcp.local.")?,
            found: HashMap::new(),
            _daemon: daemon,
        })
    }

    /// Wait, and give the names of phones that came or went.
    fn wait(&mut self, time: Duration) -> Vec<String> {
        let Finder::Search { events, found, .. } = self else {
            thread::sleep(time);
            return Vec::new();
        };
        let until = Instant::now() + time;
        let mut changed = Vec::new();
        while let Ok(event) = events.recv_deadline(until) {
            match event {
                ServiceEvent::ServiceResolved(phone) => {
                    let mut addresses: Vec<SocketAddr> = phone
                        .get_addresses()
                        .iter()
                        .map(|ip| SocketAddr::new(*ip, phone.get_port()))
                        .collect();
                    addresses.sort(); // IPv4 first
                    changed.push(phone.get_fullname().to_string());
                    found.insert(phone.get_fullname().to_string(), addresses);
                }
                ServiceEvent::ServiceRemoved(_, name) => {
                    found.remove(&name);
                    changed.push(name);
                }
                _ => {}
            }
        }
        changed
    }

    fn phones(&self) -> Vec<(String, Vec<SocketAddr>)> {
        match self {
            Finder::Fixed(address) => vec![(address.clone(), resolve(address))],
            Finder::Search { found, .. } => {
                found.iter().map(|(n, a)| (n.clone(), a.clone())).collect()
            }
        }
    }
}

/// `192.168.1.5`, `phone.local` or either with a port.
fn resolve(address: &str) -> Vec<SocketAddr> {
    address
        .to_socket_addrs()
        .or_else(|_| (address, send::PORT).to_socket_addrs())
        .map(Iterator::collect)
        .unwrap_or_default()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn an_address_may_leave_out_the_port() {
        assert_eq!(resolve("10.0.0.2"), ["10.0.0.2:45871".parse().unwrap()]);
        assert_eq!(resolve("10.0.0.2:99"), ["10.0.0.2:99".parse().unwrap()]);
        assert_eq!(resolve("not an address"), []);
    }
}
