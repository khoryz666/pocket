//! The songs in the music folder.

use std::collections::HashMap;
use std::fs::{self, File};
use std::io::{self, Read};
use std::path::{Path, PathBuf};
use std::time::UNIX_EPOCH;

use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};

/// The formats ytcut plays.
const EXTENSIONS: [&str; 8] = ["m4a", "mp3", "m4b", "aac", "ogg", "oga", "flac", "wav"];

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Entry {
    pub name: String,
    pub size: u64,
    /// Milliseconds since 1970.
    pub modified: u64,
}

/// A song as the phone is told about it.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Song {
    pub name: String,
    pub size: u64,
    pub modified: u64,
    pub sha256: String,
}

/// The songs directly in `folder`, as ytcut lists them: no hidden files, no
/// folders inside it.
pub fn list(folder: &Path) -> io::Result<Vec<Entry>> {
    let mut songs = Vec::new();
    for entry in fs::read_dir(folder)? {
        let entry = entry?;
        let Ok(name) = entry.file_name().into_string() else {
            continue;
        };
        let audio = Path::new(&name)
            .extension()
            .and_then(|e| e.to_str())
            .is_some_and(|e| EXTENSIONS.iter().any(|x| x.eq_ignore_ascii_case(e)));
        if name.starts_with('.') || !audio {
            continue;
        }
        // Follows links. A file that went away just now is not a song.
        let Ok(meta) = fs::metadata(entry.path()) else {
            continue;
        };
        if !meta.is_file() {
            continue;
        }
        let modified = meta
            .modified()
            .ok()
            .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
            .map_or(0, |d| d.as_millis() as u64);
        songs.push(Entry {
            name,
            size: meta.len(),
            modified,
        });
    }
    songs.sort_by(|a, b| a.name.cmp(&b.name));
    Ok(songs)
}

/// Remembers checksums, so that each song is read once per run.
#[derive(Default)]
pub struct Checksums(HashMap<PathBuf, (Entry, String)>);

impl Checksums {
    pub fn songs(&mut self, folder: &Path, entries: &[Entry]) -> io::Result<Vec<Song>> {
        entries
            .iter()
            .map(|entry| {
                let path = folder.join(&entry.name);
                let sha256 = match self.0.get(&path) {
                    Some((known, sum)) if known == entry => sum.clone(),
                    _ => {
                        let sum = checksum(&path)?;
                        self.0.insert(path, (entry.clone(), sum.clone()));
                        sum
                    }
                };
                Ok(Song {
                    name: entry.name.clone(),
                    size: entry.size,
                    modified: entry.modified,
                    sha256,
                })
            })
            .collect()
    }
}

fn checksum(path: &Path) -> io::Result<String> {
    let mut file = File::open(path)?;
    let mut hash = Sha256::new();
    let mut buffer = vec![0; 1 << 16];
    loop {
        let n = file.read(&mut buffer)?;
        if n == 0 {
            return Ok(hex(&hash.finalize()));
        }
        hash.update(&buffer[..n]);
    }
}

pub fn hex(bytes: &[u8]) -> String {
    bytes.iter().map(|b| format!("{b:02x}")).collect()
}

/// ytcut's music folder: the one in its settings, or the system's Music.
pub fn ytcut_folder() -> Option<PathBuf> {
    let settings = dirs::config_dir()
        .and_then(|d| fs::read_to_string(d.join("ytcut/config.toml")).ok())
        .and_then(|text| library_dir(&text));
    settings
        .or_else(dirs::audio_dir)
        .or_else(|| Some(dirs::home_dir()?.join("Music")))
}

fn library_dir(settings: &str) -> Option<PathBuf> {
    let table: toml::Table = settings.parse().ok()?;
    Some(PathBuf::from(table.get("library_dir")?.as_str()?))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn lists_what_ytcut_lists() {
        let dir = std::env::temp_dir().join(format!("pocket-list-{}", std::process::id()));
        fs::create_dir_all(dir.join("folder.mp3")).unwrap();
        for name in [
            "b.M4A",
            "望春风.m4a",
            ".hidden.mp3",
            "cover.jpg",
            "half.m4a.part",
        ] {
            fs::write(dir.join(name), "abc").unwrap();
        }
        let entries = list(&dir).unwrap();
        let names: Vec<_> = entries.iter().map(|e| e.name.as_str()).collect();
        assert_eq!(names, ["b.M4A", "望春风.m4a"]);

        let mut sums = Checksums::default();
        let songs = sums.songs(&dir, &entries).unwrap();
        assert_eq!(
            songs[0].sha256,
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        );
        fs::remove_dir_all(dir).unwrap();
    }

    #[test]
    fn reads_the_folder_from_ytcuts_settings() {
        let text = "library_dir = \"/data/songs\"\nbrowser = \"firefox\"\n";
        assert_eq!(library_dir(text), Some(PathBuf::from("/data/songs")));
        assert_eq!(library_dir("browser = \"firefox\""), None);
    }
}
