# Pocket

Your [ytcut](https://github.com/khoryz666/ytcut) songs, on your Android phone.

Pocket is a music player for the songs in your computer's Music folder. Pair the phone once. After that, open the app near your computer and the songs come over by themselves. No account, no cloud, no cable, no ads.

This project began as a fork of [zishaan1911/cove-music](https://github.com/zishaan1911/cove-music), and its history is kept here. Cove streams from Google Drive, GitHub or Navidrome. Pocket plays files on the phone and has its own screens, player, sync and storage.

<p align="center">
  <img src="docs/songs.png" width="150" alt="Songs: the playing one is a card in the pocket at the bottom">
  <img src="docs/play.png" width="150" alt="The player: the card pulled out, with a stitched record">
  <img src="docs/lists.png" width="150" alt="Lists: each is a pocket with its number of songs">
  <img src="docs/lagoon.png" width="150" alt="Songs in Lagoon colours">
  <img src="docs/carmine.png" width="150" alt="Songs in Carmine colours">
</p>

## The app

| | |
|---|---|
| **Songs** | Everything, by new, title or artist. Search and Shuffle are at the top. |
| **Lists** | Favourites, and lists you make. They survive renaming a song in ytcut. |
| **The pocket** | The playing song sticks out of it. Tap to pull it out: queue, shuffle, repeat, sleep timer. |
| **Background** | Plays on with the screen off or the app closed. Lock screen and headset buttons work. |
| **Colours** | Plum, Lagoon, Lilac and Carmine, by day and by night, behind the palette in Lists. From Sanzo Wada's *A Dictionary of Color Combinations* (1933). |

## Set up

1. **Phone:** download the APK from [Releases](https://github.com/khoryz666/pocket/releases/latest) and open it. It needs Android 8 or newer.
2. **Computer:** run `nix run github:khoryz666/pocket`, or `cargo install --git https://github.com/khoryz666/pocket pocket`.
3. **Pair:** open Pocket on the phone, tap Scan code, and point it at the code in the terminal.

Leave `pocket` running and new songs arrive a few seconds after ytcut saves them, whenever the app is open.

To run it in the background from login, with Nix and Home Manager:

```nix
# flake inputs: pocket.url = "github:khoryz666/pocket";
imports = [ pocket.homeModules.default ];
services.pocket.enable = true;
```

Run `pocket` once in a terminal to pair. The service waits until you have.

```sh
pocket                      # ytcut's music folder
pocket ~/OtherSongs         # another folder
pocket --once               # sync, then stop
pocket --pair               # show the code again
pocket --phone 10.0.0.5     # when the phone is not found by itself
```

## How sync works

The phone listens while the app is open, and the computer connects to it. To find the phone, the computer must hear mDNS (UDP port 5353). On NixOS, `services.avahi.enable = true;` opens it.

```mermaid
sequenceDiagram
    participant C as Computer (pocket)
    participant P as Phone (Pocket)
    P-->>C: announces itself on the Wi-Fi (mDNS)
    C->>P: connects, both prove they know the pairing code
    C->>P: list of songs, with a checksum of each
    P->>C: the ones it does not have
    C->>P: those songs
    P->>P: checks each one, then adds it
    P->>P: removes songs that are gone from the computer
```

- **The computer decides.** A song you delete in ytcut goes away on the phone at the next sync. Nothing on the phone changes the computer.
- **Nothing half done.** A song appears only after its checksum matches. If the connection drops, the next sync carries on from there.
- **An empty folder removes nothing.** An unplugged drive looks like one.
- **Only your computer can send.** A stranger on the same network cannot add, change or remove songs. The songs are not encrypted on the way, so someone on the same open Wi-Fi could see them pass.

### When the phone is not found

University and guest networks often keep devices apart. Turn on the phone's hotspot, or USB tethering with a cable, and connect the computer to it. If it still is not found, run the `pocket --phone` line that the Sync page shows.

## Build

```sh
nix develop
./gradlew testDebugUnitTest assembleRelease   # app/build/outputs/apk/release/app-release.apk
cd computer && cargo test
```

A build of your own is signed with your computer's debug key, so it does not install over a release. Removing the app first also removes your playlists. Releases are signed as in [docs/signing.md](docs/signing.md).

If the phone stops the music by itself after a while, set Pocket's battery use to *Unrestricted* in Android's settings. Some makers close apps in the background.

## Licence

None yet. The project this began from has no licence. Only a few of its build files are still in use, but its code is in this history, and this repository cannot grant a licence for that. The font, Barlow, is under the [Open Font License](app/src/main/assets/OFL.txt).
