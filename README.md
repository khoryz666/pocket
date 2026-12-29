<p align="center"><img src="site/brand/mark.svg" width="88" alt=""></p>

<h1 align="center">Pocket</h1>

<p align="center">Your ytcut songs, on your phone.</p>

<p align="center">
  <a href="https://khoryz666.github.io/pocket/">Website</a>,
  <a href="https://github.com/khoryz666/pocket/releases/latest">Download</a>,
  <a href="CHANGELOG.md">Changes</a>,
  <a href="https://khoryz666.github.io/ytcut/">ytcut</a>
</p>

<p align="center">
  <img src="docs/shots/songs.png" width="155" alt="Songs: the playing one is a card in the pocket at the bottom">
  <img src="docs/shots/play.png" width="155" alt="The player: the card pulled out, with a stitched record">
  <img src="docs/shots/lists.png" width="155" alt="Lists: each is a pocket with its number of songs">
  <img src="docs/shots/lagoon.png" width="155" alt="Songs in Lagoon colours">
  <img src="docs/shots/carmine.png" width="155" alt="Songs in Carmine colours">
</p>

Pocket is an Android music player for the songs in your computer's music folder. Pair the phone
once. After that, new songs come over the Wi-Fi whenever the app is open near your computer. It has
no account, no cloud and no ads.

## How it works

| | |
|---|---|
| **Songs** | Everything, by new, title or artist. Search and Shuffle are at the top. |
| **Lists** | Favourites, and lists you make. A song stays in them when ytcut renames it. |
| **The pocket** | Holds the playing song. Tap to pull it out, for the queue, shuffle, repeat and the sleep timer. |
| **Background** | Plays on with the screen off or the app closed. The lock screen and headset buttons work. |
| **Colours** | Plum, Lagoon, Lilac and Carmine, by day and by night. The palette button is in Lists. |
| **Sync** | The computer decides. A song deleted there goes away on the phone too. Nothing on the phone changes the computer. |
| **Lost connection** | A song appears only when it arrived whole. The next sync carries on with the rest. |
| **Empty folder** | Removes nothing, because an unplugged drive looks the same. |

![Flow: ytcut saves a song, pocket sees it, finds the phone and checks the code. It sends the list, then the missing songs. Each song that arrived whole is added, and songs gone from the computer are removed.](docs/diagrams/pocket-flow.drawio.svg)

## Privacy

Your songs go straight from your computer to your phone. Pocket contacts nobody else.

- **The code** is known only to your computer and your phone. Without it, nobody on the network can
  add, change or remove songs.
- **The songs** are not encrypted on the way. Someone on the same open Wi-Fi could see them pass.
- **The camera** is only for scanning the code. You can type the code instead.

## Limits

- **Sync** needs the app open on the phone. Music plays on without it.
- **Folders** inside the music folder are skipped.
- **Your lists** are only on the phone. Removing the app removes them.
- **Some phones** close apps in the background. If the music stops by itself, set Pocket's battery
  use to *Unrestricted* in Android's settings.

## Install

1. **Phone.** Download the APK from [Releases](https://github.com/khoryz666/pocket/releases/latest)
   and open it. It needs Android 8 or newer.
2. **Computer.** Run `nix run github:khoryz666/pocket`. Without Nix, run
   `cargo install --git https://github.com/khoryz666/pocket pocket`, then `pocket`.
3. **Pair.** Open Pocket on the phone, tap **Scan code** and point it at the code in the terminal.

```sh
pocket                      # ytcut's music folder
pocket ~/OtherSongs         # another folder
pocket --once               # send once, then stop
pocket --pair               # show the code again, for another phone
pocket --phone 10.0.0.5     # when the phone is not found by itself
```

To run it from login with Home Manager, pair once in a terminal, then add this.

```nix
# flake inputs: pocket.url = "github:khoryz666/pocket";
imports = [ pocket.homeModules.default ];
services.pocket.enable = true;
```

### When the phone is not found

- **On NixOS**, set `services.avahi.enable = true;`. It opens UDP port 5353, where the phone
  announces itself.
- **On a university or guest network**, devices are often kept apart. Turn on the phone's hotspot or
  USB tethering, and connect the computer to it.
- **Otherwise**, run the `pocket --phone` line that the Sync page shows.

## Build

The flake has everything: Rust, the JDK and the Android SDK.

```sh
nix build                                     # tests, then result/bin/pocket
nix develop                                   # or direnv allow
./gradlew testDebugUnitTest assembleRelease   # tests, then app/build/outputs/apk/release/app-release.apk
cd computer && cargo test                     # tests for the computer's side
```

An APK you build is signed with your own debug key, so Android does not install it over a release.

| Path | What it holds |
|---|---|
| `app/` | The Android app: screens, player, library and the phone's side of sync. |
| `computer/` | The `pocket` command. `src/send.rs` describes what the two sides say. |
| `docs/` | Pictures, diagrams and the signing notes. |
| `site/` | The website. A push to `main` publishes it. |

![Architecture: on the computer, main watches the music folder and send talks to the phone. On the phone, SyncServer and Receiver fill the Library, which the screens and the player read.](docs/diagrams/pocket-architecture.drawio.svg)

![Data: favourites and playlists point at songs by their sound, and the queue points at them by file name.](docs/diagrams/pocket-data.drawio.svg)

## Release

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Add a `## [x.y.z]` section to `CHANGELOG.md`.
3. Push a `vx.y.z` tag. The Release workflow tests, builds, signs and publishes the APK.

Signing keys: [docs/signing.md](docs/signing.md).

## Licence

[MIT](LICENSE). The idea came from [cove-music](https://github.com/zishaan1911/cove-music) by
[zishaan1911](https://github.com/zishaan1911), where this project began. The code was then written
anew. Commits before `9dd4b7c` are cove-music itself, which has no licence, so MIT does not cover them.

The font is Barlow, under the [SIL Open Font License](app/src/main/assets/OFL.txt). The colours come
from Sanzo Wada's *A Dictionary of Color Combinations* (1933).
