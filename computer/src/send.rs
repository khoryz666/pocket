//! One conversation with the phone. Both sides prove that they know the pairing
//! code, then the phone asks for the songs it does not have.
//!
//! ```text
//! computer  POCKET1 <nonce>
//! phone     <nonce> <proof>                or UNPAIRED
//! computer  <length> <proof>, then a JSON list of all songs
//! phone     {"want": ["name", ...]}        or {"error": "..."}
//! computer  the bytes of those songs, one after another
//! phone     {"added": 2, "removed": 1}     or {"error": "..."}
//! ```
//!
//! The list carries a checksum of each song, so the proof covers the songs too.
//! Nothing is hidden: someone on the same network could see the songs go by.

use std::fs::File;
use std::io::{self, BufRead, BufReader, Read, Write};
use std::net::TcpStream;
use std::path::Path;
use std::time::Duration;

use anyhow::{bail, ensure, Context, Result};
use hmac::Mac;
use serde::Deserialize;

use crate::pairing::Code;
use crate::songs::{hex, Song};

pub const PORT: u16 = 45871;

/// The phone does not know this computer's code.
#[derive(Debug)]
pub struct NotPaired;

impl std::fmt::Display for NotPaired {
    fn fmt(&self, f: &mut std::fmt::Formatter) -> std::fmt::Result {
        f.write_str("the phone is not paired with this computer")
    }
}

impl std::error::Error for NotPaired {}

#[derive(Debug, Default, PartialEq, Eq, Deserialize)]
#[serde(default)]
struct Answer {
    want: Vec<String>,
    added: usize,
    removed: usize,
    error: Option<String>,
}

#[derive(Debug, PartialEq, Eq)]
pub struct Done {
    pub added: usize,
    pub removed: usize,
}

pub fn send(
    stream: &TcpStream,
    code: &Code,
    folder: &Path,
    songs: &[Song],
    mut progress: impl FnMut(usize, usize, &str),
) -> Result<Done> {
    let mut output = stream;
    let mut input = BufReader::new(stream);

    let mut nonce = [0u8; 16];
    getrandom::fill(&mut nonce)?;
    let ours = hex(&nonce);
    output.write_all(format!("POCKET1 {ours}\n").as_bytes())?;

    let hello = line(&mut input)?;
    let Some((theirs, proof)) = hello.split_once(' ') else {
        ensure!(
            hello == "UNPAIRED",
            "the phone's Pocket speaks another version; update both"
        );
        return Err(NotPaired.into());
    };
    code.proof(&[b"phone", ours.as_bytes(), theirs.as_bytes()])
        .verify_slice(&unhex(proof).unwrap_or_default())
        .map_err(|_| NotPaired)?;

    let list = serde_json::to_vec(songs)?;
    let proof = code
        .proof(&[b"songs", ours.as_bytes(), theirs.as_bytes(), &list])
        .finalize()
        .into_bytes();
    output.write_all(format!("{} {}\n", list.len(), hex(&proof)).as_bytes())?;
    output.write_all(&list)?;

    let want = answer(&mut input)?.want;
    for (i, name) in want.iter().enumerate() {
        // Only what was offered: the phone cannot ask for any other file.
        let song = songs
            .iter()
            .find(|s| s.name == *name)
            .context("the phone asked for a song that is not in the folder")?;
        progress(i + 1, want.len(), name);
        let file = File::open(folder.join(name)).with_context(|| name.clone())?;
        let sent = io::copy(&mut file.take(song.size), &mut output)
            // The phone says why it stopped listening, if it can.
            .or_else(|e| {
                stream.set_read_timeout(Some(Duration::from_secs(1)))?;
                match answer(&mut input) {
                    Err(said) if !said.is::<io::Error>() => Err(said),
                    _ => Err(anyhow::Error::from(e).context("the connection was lost")),
                }
            })?;
        ensure!(sent == song.size, "{name} changed while it was being sent");
    }
    let done = answer(&mut input)?;
    Ok(Done {
        added: done.added,
        removed: done.removed,
    })
}

fn line(input: &mut impl BufRead) -> Result<String> {
    let mut text = String::new();
    // Room for the names of about 100,000 songs.
    input
        .take(32 << 20)
        .read_line(&mut text)
        .context("the phone does not answer")?;
    match text.strip_suffix('\n') {
        Some(text) => Ok(text.to_string()),
        None => bail!("the phone hung up"),
    }
}

fn answer(input: &mut impl BufRead) -> Result<Answer> {
    let answer: Answer = serde_json::from_str(&line(input)?)?;
    match answer.error {
        Some(error) => bail!("{error}"),
        None => Ok(answer),
    }
}

fn unhex(text: &str) -> Option<Vec<u8>> {
    let digits: Option<Vec<u8>> = text
        .chars()
        .map(|c| c.to_digit(16).map(|d| d as u8))
        .collect();
    let digits = digits?;
    let (pairs, rem) = digits.as_chunks::<2>();
    if !rem.is_empty() {
        return None;
    }
    Some(pairs.iter().map(|[hi, lo]| (hi << 4) | lo).collect())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::songs::{list, Checksums};
    use std::fs;
    use std::net::TcpListener;
    use std::path::PathBuf;
    use std::thread;
    use std::time::Instant;

    fn folder(name: &str) -> PathBuf {
        let dir = std::env::temp_dir().join(format!("pocket-{name}-{}", std::process::id()));
        fs::create_dir_all(&dir).unwrap();
        fs::write(dir.join("a.mp3"), "first").unwrap();
        fs::write(dir.join("望春风.m4a"), "second").unwrap();
        dir
    }

    #[test]
    fn unhex_rejects_odd_length_and_invalid_hex() {
        assert_eq!(unhex("0aff"), Some(vec![0x0a, 0xff]));
        assert_eq!(unhex("abc"), None);
        assert_eq!(unhex("zz"), None);
    }

    /// The same numbers are in the app's test, so both sides stay in step.
    #[test]
    fn proof_matches_the_app() {
        let proof = Code::known("ABCDEFGHJKLMNPQR").proof(&[b"phone", b"00", b"ff"]);
        assert_eq!(
            hex(&proof.finalize().into_bytes()),
            "105705d714415c6d9289667289632d38e8ba9cd76219bf17607a633e47119f76"
        );
    }

    /// A phone that wants every song and gives back what it got.
    fn phone(listener: TcpListener, code: Code) -> thread::JoinHandle<Vec<Vec<u8>>> {
        thread::spawn(move || {
            let (stream, _) = listener.accept().unwrap();
            let mut input = BufReader::new(&stream);
            let mut output = &stream;
            let hello = line(&mut input).unwrap();
            let ours = hello.strip_prefix("POCKET1 ").unwrap();
            let proof = code.proof(&[b"phone", ours.as_bytes(), b"77"]);
            writeln!(output, "77 {}", hex(&proof.finalize().into_bytes())).unwrap();
            let Ok(head) = line(&mut input) else {
                return Vec::new();
            };
            let (length, proof) = head.split_once(' ').unwrap();
            let mut list = vec![0; length.parse().unwrap()];
            input.read_exact(&mut list).unwrap();
            code.proof(&[b"songs", ours.as_bytes(), b"77", &list])
                .verify_slice(&unhex(proof).unwrap())
                .unwrap();
            let songs: Vec<Song> = serde_json::from_slice(&list).unwrap();
            let names: Vec<_> = songs.iter().map(|s| &s.name).collect();
            writeln!(output, "{}", serde_json::json!({ "want": names })).unwrap();
            let got = songs
                .iter()
                .map(|s| {
                    let mut bytes = vec![0; s.size as usize];
                    input.read_exact(&mut bytes).unwrap();
                    bytes
                })
                .collect();
            writeln!(output, r#"{{"added": 2, "removed": 1}}"#).unwrap();
            got
        })
    }

    #[test]
    fn sends_the_songs_the_phone_wants() {
        let dir = folder("send");
        let songs = Checksums::default()
            .songs(&dir, &list(&dir).unwrap())
            .unwrap();
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let stream = TcpStream::connect(listener.local_addr().unwrap()).unwrap();
        let phone = phone(listener, Code::known("ABCDEFGHJKLMNPQR"));
        let mut seen = Vec::new();
        let done = send(
            &stream,
            &Code::known("ABCDEFGHJKLMNPQR"),
            &dir,
            &songs,
            |i, n, name| seen.push(format!("{i}/{n} {name}")),
        );
        assert_eq!(
            done.unwrap(),
            Done {
                added: 2,
                removed: 1
            }
        );
        assert_eq!(seen, ["1/2 a.mp3", "2/2 望春风.m4a"]);
        assert_eq!(
            phone.join().unwrap(),
            [b"first".to_vec(), b"second".to_vec()]
        );
        fs::remove_dir_all(dir).unwrap();
    }

    /// As when the phone leaves the Wi-Fi in the middle of a song.
    #[test]
    fn gives_up_soon_on_a_phone_that_goes_silent() {
        let dir = folder("silent");
        fs::write(dir.join("long.wav"), vec![0; 40 << 20]).unwrap();
        let songs = Checksums::default()
            .songs(&dir, &list(&dir).unwrap())
            .unwrap();
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let stream = TcpStream::connect(listener.local_addr().unwrap()).unwrap();
        stream
            .set_write_timeout(Some(Duration::from_millis(300)))
            .unwrap();
        let code = Code::known("ABCDEFGHJKLMNPQR");
        let phone = thread::spawn(move || {
            let (stream, _) = listener.accept().unwrap();
            let mut input = BufReader::new(&stream);
            let hello = line(&mut input).unwrap();
            let ours = hello.strip_prefix("POCKET1 ").unwrap();
            let proof = Code::known("ABCDEFGHJKLMNPQR").proof(&[b"phone", ours.as_bytes(), b"77"]);
            let proof = hex(&proof.finalize().into_bytes());
            writeln!(&stream, "77 {proof}\n{{\"want\": [\"long.wav\"]}}").unwrap();
            stream.try_clone().unwrap() // Open, and never read again.
        });
        let start = Instant::now();
        let error = send(&stream, &code, &dir, &songs, |_, _, _| {}).unwrap_err();
        assert!(start.elapsed() < Duration::from_secs(5));
        assert!(format!("{error:#}").starts_with("the connection was lost"));
        drop(phone.join().unwrap());
        fs::remove_dir_all(dir).unwrap();
    }

    #[test]
    fn tells_nothing_to_a_phone_with_another_code() {
        let dir = folder("stranger");
        let songs = Checksums::default()
            .songs(&dir, &list(&dir).unwrap())
            .unwrap();
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let stream = TcpStream::connect(listener.local_addr().unwrap()).unwrap();
        let phone = phone(listener, Code::known("ZZZZZZZZZZZZZZZZ"));
        let error = send(
            &stream,
            &Code::known("ABCDEFGHJKLMNPQR"),
            &dir,
            &songs,
            |_, _, _| {},
        );
        assert!(error.unwrap_err().is::<NotPaired>());
        drop(stream);
        assert!(phone.join().unwrap().is_empty());
        fs::remove_dir_all(dir).unwrap();
    }
}
