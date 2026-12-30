# Updating the app and boots from a phone

Status: **approved** 30 December 2026.

## Why
On a ski trip there is no PC. A fix made from a phone (a Claude cloud session on this repository) has to reach
the phone app and both boots over 5G, with no way of bricking a boot that is sealed on a ski boot.

## Goals
- Build app and firmware without the PC.
- Install the app update on the phone, keeping saved sessions.
- Update each boot from the app.
- A bad boot update recovers by itself.

Not goals: an app store release, updates without the user asking, any server of our own (no Azure).

## Approaches
| Approach | Trade-off | Verdict |
|---|---|---|
| GitHub Actions and Releases, app sends firmware over Bluetooth | New transfer code on both sides; nothing to set up on the hill | **Chosen** |
| Same releases, boot downloads over the phone's hotspot | Less code; needs hotspot setup and Wi-Fi on, and fiddling in the cold | Rejected |
| Own Azure service | Costs money and upkeep, does nothing Releases cannot | Rejected |

## Design

### Build and release
- A workflow runs on pushes to `main`, `feat/**` and `claude/**` (so a push from a phone session builds), and
  on demand once it is on `main`.
- It runs the unit tests and host tests, then builds the debug APK, one firmware for both boots (`xiao-boot`).
- It publishes a release holding the two files and `manifest.json` (target, build id, size, SHA-256, signature).
  A build whose tests fail publishes nothing.
- The APK is signed with the debug keystore from this PC, held as a repository secret, so it installs over the
  current app without losing data.

### App update
The app gets an **Updates** screen on the Boots tab: it shows the latest release and each boot's build id. The
app itself is downloaded through the browser and installed with Android's installer.

### Boot update
- The app downloads the image while it has signal, so the boot can be updated later without it.
- A new BLE characteristic takes `begin(size, signature)`, numbered data blocks with acknowledgements, and `end`.
- The boot writes to the unused app slot (2 MB; an image is about 1.1 MB today) and switches only if the
  whole image arrived and its signature is valid.
- **Signed images.** The boots accept Bluetooth connections from anyone, so without this a stranger could load
  firmware. The signature also covers the hardware name, so an image for other hardware is refused. ECDSA P-256: the private key is a repository secret, the public key is built into the firmware.
- **Rollback.** Applies to Bluetooth installs only; PC uploads are accepted as before. The new firmware stays on trial until the app reconnects, sees a live sensor and confirms it.
  Without that confirmation within 5 minutes it restarts into the old one (override `verifyRollbackLater`).
- **No going back to an older build over Bluetooth.** The build number is part of what is signed, and the boot
  refuses a lower one than it has confirmed. To undo a change, revert it and release again; USB can install anything.
- Refused while recording, while unsent data is held, or with the battery below 3.6 V.
- Time: expect a few minutes per boot. Unmeasured.

### Passwords
The repository is public, so released firmware must contain no Wi-Fi or update password. The boot keeps them in
its settings storage (NVS), which updates leave alone. Each board is flashed once from the PC, which copies
them there from `wifi_config.h`. A build with none never overwrites stored ones.

### Dropped phone link
A boot in on-snow mode that is not recording and has had no phone for 5 minutes returns to diagnostics mode, so
Wi-Fi comes back without a power cycle.

## Claude from the phone
Cloud sessions see only pushed code and cannot reach the boots or the phone. They change code and run tests;
the workflow builds; the app installs.

## Verification
Host tests for the block protocol and signature check. On the bench, on one board at a time with USB to hand:
a good update; a broken-off transfer; a wrong signature; an image that crashes at start (must roll back).
Rollback depends on the bootloader already on the board, so it is proven here before anyone relies on it.

## Needs a separate OK when built
Uploading the keystore and a new signing key to GitHub as secrets.
