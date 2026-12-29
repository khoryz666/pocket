//! The code that both sides know. It is 16 letters and digits, 80 random bits,
//! so listening to the network does not help anyone to guess it.

use std::fs;
use std::io::{self, Write};
use std::path::{Path, PathBuf};

use hmac::{Hmac, Mac};
use qrcode::render::unicode::Dense1x2;
use qrcode::QrCode;
use sha2::Sha256;

/// No I, O, 0 or 1: they look alike.
const ALPHABET: &[u8; 32] = b"ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const LENGTH: usize = 16;

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Code(String);

pub fn file() -> Option<PathBuf> {
    Some(dirs::config_dir()?.join("pocket/code"))
}

impl Code {
    pub fn new() -> Result<Code, getrandom::Error> {
        let mut bytes = [0u8; LENGTH];
        getrandom::fill(&mut bytes)?;
        Ok(Code(
            bytes
                .iter()
                .map(|b| ALPHABET[usize::from(b % 32)] as char)
                .collect(),
        ))
    }

    #[cfg(test)]
    pub fn known(text: &str) -> Code {
        Code(text.to_string())
    }

    /// The saved code, or `None` when there is none or it is damaged.
    pub fn load(path: &Path) -> Option<Code> {
        let text = fs::read_to_string(path).ok()?;
        let text = text.trim();
        let valid = text.len() == LENGTH && text.bytes().all(|b| ALPHABET.contains(&b));
        valid.then(|| Code(text.to_string()))
    }

    /// Only the owner can read the file.
    pub fn save(&self, path: &Path) -> io::Result<()> {
        if let Some(dir) = path.parent() {
            fs::create_dir_all(dir)?;
        }
        let mut options = fs::OpenOptions::new();
        options.write(true).create(true).truncate(true);
        #[cfg(unix)]
        std::os::unix::fs::OpenOptionsExt::mode(&mut options, 0o600);
        options.open(path)?.write_all(self.0.as_bytes())
    }

    /// Proof of knowing the code, for one use: `parts` hold both sides' nonces.
    pub fn proof(&self, parts: &[&[u8]]) -> Hmac<Sha256> {
        let mut mac = Hmac::<Sha256>::new_from_slice(self.0.as_bytes())
            .expect("HMAC takes a key of any length");
        for part in parts {
            mac.update(part);
        }
        mac
    }

    /// The code to scan and, under it, to type. The colours are fixed, because
    /// a camera needs dark on light whatever the terminal's theme is.
    pub fn picture(&self) -> String {
        let qr = QrCode::new(format!("POCKET:{}", self.0)).expect("a short text fits");
        let rows = qr.render::<Dense1x2>().build();
        let mut out = String::new();
        for row in rows.lines() {
            out += &format!("  \x1b[38;5;16;48;5;231m{row}\x1b[0m\n");
        }
        let groups: Vec<&str> = (0..LENGTH).step_by(4).map(|i| &self.0[i..i + 4]).collect();
        out + &format!("\n  {}\n", groups.join("-"))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_code_survives_saving_and_is_private() {
        let path = std::env::temp_dir().join(format!("pocket-code-{}/code", std::process::id()));
        let code = Code::new().unwrap();
        code.save(&path).unwrap();
        assert_eq!(Code::load(&path), Some(code.clone()));
        assert_ne!(Code::new().unwrap(), code);
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            let mode = fs::metadata(&path).unwrap().permissions().mode();
            assert_eq!(mode & 0o777, 0o600);
        }
        fs::write(&path, "too short").unwrap();
        assert_eq!(Code::load(&path), None);
        fs::remove_dir_all(path.parent().unwrap()).unwrap();
    }
}
