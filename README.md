# PowerBoot

**A Rufus-inspired bootable USB creator for Android — written in Kotlin with Jetpack Compose and a dark navy / electric-blue theme.**

PowerBoot brings the direct Rufus workflow to a phone or tablet with USB On-The-Go: choose a USB drive, choose a boot image, confirm, write it byte-for-byte, and verify the result. It talks to USB mass-storage drives through Android's USB host APIs using the SCSI transparent command set over Bulk-Only Transport (BOT) — no root, no native library, and no desktop PC.

> **Scope, honestly:** this is an independent Android adaptation, not a line-for-line port of Rufus. Rufus relies on Windows APIs that let it format filesystems, extract ISOs and install bootloaders. Stock Android doesn't expose those capabilities to apps over OTG, so PowerBoot implements the **raw-write path** properly: raw disk images and raw-writable hybrid ISOs. See [Limitations](#limitations).

## Highlights

| | |
|---|---|
| **Target drive** | Finds USB mass-storage interfaces (class 8, subclass 6, protocol `0x50`), asks Android for USB permission, then probes with `TEST UNIT READY`, `INQUIRY` and `READ CAPACITY(10/16)`. |
| **Boot image** | Uses Android's document picker (SAF) and inspects the image without loading it into memory: raw `.img/.raw/.dd/.bin/.wic` files and hybrid ISOs are accepted; optical-only ISOs, official Windows ISOs, compressed files and virtual disks are blocked with an explanation. The ISO 9660 tree is checked for `sources/install.wim` / `install.esd`. |
| **Write** | Streams the image straight to the drive with SCSI `WRITE(10)` / `WRITE(16)`, padding a non-sector-aligned tail only with zeros inside the final block. |
| **Verify** | Optionally flushes the drive, reads every byte back with `READ(10/16)`, compares it with the source and reports the SHA-256 of the bytes actually written. |
| **Cleanup** | Optionally zeros the last 1 MiB when the image doesn't fill the drive, clearing leftover backup GPT / boot signatures. |
| **Safety** | USB permission is requested per drive; the flash requires an explicit confirmation dialog and a checked “I understand…” box; the flash screen disables navigation, asks before stopping and keeps the screen awake. |
| **Activity log** | Timestamped in-memory session log with levels, exportable as a `.txt` file through the system save dialog. |
| **Design** | Jetpack Compose Material 3, custom navy / electric-blue dark theme, custom progress ring, responsive single-column layout, vector adaptive icon. |
| **Privacy** | No `INTERNET` permission, no telemetry, no ads, no analytics. The selected image never leaves the phone. |

## Screens

The app has three bottom-navigation tabs and two full-screen flows:

- **Create** — target drive → boot image → flash options → confirm → flash.
- **Flashing** — overall progress ring, current stage, speed / elapsed / remaining, stage timeline, stop confirmation.
- **Result** — verified success summary with SHA-256, or a failure / stopped result with next steps.
- **Activity** — newest-first timestamped log, save and clear.
- **About** — capabilities, limits, Rufus attribution, GPL-3.0 licence and notices.

## Preview

![PowerBoot UI overview: choose a drive, write and verify, confirm the result](docs/screenshots/overview.png)

These images are rendered from the real Jetpack Compose screens by the Robolectric UI tests (not mockups or Photoshop). Individual captures: [ready setup](docs/screenshots/create-ready.png) (the whole vertically scrolling Create page), [empty state](docs/screenshots/home-empty.png), [flashing progress](docs/screenshots/progress-writing.png), [verified success](docs/screenshots/result-success.png) and [About](docs/screenshots/about.png).

### Verified on a real device

![PowerBoot 1.0.0 running on a Xiaomi Pad 5](docs/screenshots/mi-pad-5.png)

On 2026-12-24 the release APK was installed on a **Xiaomi Pad 5 (`21051182G`, Android 13)** over wireless ADB and launched successfully. The screenshot above is the app running on that tablet: the dark navy/electric-blue theme, Create screen, empty-drive state and bottom navigation all render correctly. No USB OTG drive was attached during this check, so the drive-access and flashing paths still need the [device testing checklist](docs/DEVICE_TESTING.md).

## Requirements

- Android 8.0 (API 26) or newer.
- A phone or tablet with USB host (OTG) support and a suitable USB-C / micro-USB OTG adapter.
- A USB flash drive, USB card reader with a card inserted, or a USB SSD enclosure that exposes the **SCSI transparent command set over Bulk-Only Transport** (`class 8 / subclass 6 / protocol 0x50`). UAS-only SSDs, hubs, docks and optical drives are not supported.
- A raw disk image or a **hybrid** ISO. For example: Ubuntu, Fedora, Linux Mint, Debian hybrid ISOs, Raspberry Pi OS `.img`, Armbian `.img`, or similar raw-writable images.

## Build

Prerequisites: **JDK 17**, **Android SDK Platform 35**, **Build-Tools 35.0.0** (the Android Gradle Plugin also uses 34.0.0 and can install it automatically). The Gradle wrapper pins Gradle 8.11.1.

```bash
# Point Gradle at your Android SDK (or create local.properties with sdk.dir=...)
export ANDROID_HOME=/path/to/android-sdk

./gradlew testDebugUnitTest        # 47 JVM + Robolectric Compose tests
./gradlew assembleDebug
```

On Windows use `gradlew.bat`. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`; copies of the built artifacts are provided at `dist/PowerBoot-1.0.0-debug.apk` and `dist/PowerBoot-1.0.0-release.apk`. The release APK is R8-minified and shrunk to about 1.1 MB, but is signed with the debug keystore for local installation.

Install on a connected phone:

```bash
adb install -r dist/PowerBoot-1.0.0-debug.apk
```

A release build can be produced with `./gradlew assembleRelease`. For local convenience the release build type is signed with the debug keystore; **replace that with a private release keystore before publishing** (see `app/build.gradle.kts`). R8 shrinking is enabled for release.

## Usage

1. Connect a USB drive through an OTG adapter. Android may show a “USB drive connected” notification — PowerBoot lists compatible drives inside the app.
2. Tap the drive. Android shows a USB-access prompt; allow it. PowerBoot then reads the drive's capacity and sector size. With one drive it is selected automatically once accessible.
3. Tap **Choose an ISO or IMG** and pick your image. Read the classification card:
   - green **RAW-WRITABLE** means it can be flashed;
   - red **BLOCKED** explains why it can't (for example, an official Windows ISO or a non-hybrid ISO).
4. Optionally tap **SHA-256** to hash the image first.
5. Leave **Verify after writing** on for the safest result. **Clear tail boot signatures** is useful when the image is smaller than the drive.
6. Tap **Flash drive**, read the confirmation, tick “I understand…”, then **Erase & flash**.
7. Keep PowerBoot in the foreground and the cable connected until the result screen appears. You can stop, but the drive will be incomplete.
8. On success, unplug the drive and boot your PC from it. If Android doesn't remount the drive afterwards, reconnect it or reboot the phone.

The [device testing checklist](docs/DEVICE_TESTING.md) has a manual QA matrix, sample images and expected log output.

## Limitations

- **No filesystem formatting** (FAT32, exFAT, NTFS, ext, UDF, ReFS, …). PowerBoot does not create or mount filesystems.
- **No ISO extraction or bootloader installation.** An optical-only ISO is rejected because a raw write would probably not boot. Official Microsoft Windows installation ISOs are rejected for the same reason; use Rufus on Windows to build a Windows installer.
- **No compression support**: `.zip`, `.gz`, `.xz`, `.bz2`, `.7z`, `.rar`, `.zst`, `.lz4` must be extracted first.
- **No DMG / VHD / VHDX / VDI / VMDK conversion.**
- **No UAS-only drives, USB hubs/docks or optical drives.** Only SCSI Bulk-Only Transport is implemented; multi-LUN readers use LUN 0.
- **No background service.** Flashing runs while the app and its ViewModel are alive; leaving or killing the app can leave a drive incomplete. The screen is kept awake during a flash. Implementing a foreground service is a sensible next step for long writes.
- **Requires a reasonably standard USB mass-storage implementation.** Cheap or unusual bridges may time out, ignore `SYNCHRONIZE CACHE`, or return unusual sense codes. Logs and sense translation are included to help diagnose them.
- **USB flashing has not yet been verified on physical OTG hardware.** The release APK is verified to install and launch on a Xiaomi Pad 5 (Android 13), and the protocol framing, command encoding, image classifier and flash/verify engine are covered by JVM unit tests; the USB transport itself still needs a real drive for end-to-end validation.

## How it works

```
MainActivity
  └─ PowerBootApp (Compose, Material 3, dark blue theme)
       ├─ CreateScreen / FlashProgressScreen / FlashResultScreen
       ├─ ActivityScreen / AboutScreen
       └─ MainViewModel  (StateFlow state machine, USB permission broadcasts)
            ├─ UsbDriveRepository ── UsbManager, UsbDeviceConnection
            │    └─ MassStorageBlockDevice ── BulkOnlyTransport ── CBW / data / CSW
            ├─ ImageRepository ── ContentResolver (SAF), SHA-256 stream
            └─ FlashEngine (pure Kotlin) ── BlockDevice + boot image + options
```

### USB data path

- **Enumeration**: `UsbManager.deviceList` is filtered to interfaces with class `USB_CLASS_MASS_STORAGE` (8), subclass 6 (SCSI transparent), protocol `0x50` (Bulk-Only Transport), with one bulk IN and one bulk OUT endpoint.
- **Open**: after permission, `openDevice()` + `claimInterface(interface, true)` detaches any kernel driver and exposes raw sectors; the interface is released and the connection closed afterwards.
- **Framing**: each command is a 31-byte Command Block Wrapper (CBW), an optional data phase, then a 13-byte Command Status Wrapper (CSW). Bulk transfers are chunked to 16 KiB and loop over partial results; the class reset + endpoint `CLEAR_FEATURE(HALT)` recovery sequence is used after stalls or phase errors.
- **Commands**: `INQUIRY`, `TEST UNIT READY`, `REQUEST SENSE`, `READ CAPACITY(10/16)`, `READ(10/16)`, `WRITE(10/16)`, `SYNCHRONIZE CACHE(10)`.
- **Probe**: waits up to ~3 s for a freshly attached drive to become ready, rejects optical peripheral types, reads capacity and block size, and validates the sector size.
- **Chunking**: `WRITE(10/16)` gets at most 2,048 blocks per command; the engine normally sends 256 KiB chunks, padded to a whole number of blocks.

### Image classification

`ImageClassifier` makes only a handful of positioned reads (`readAt(offset, length)`) — never a full-file load:

- reads the first 64 KiB for the MBR signature / partition table, the GPT header, ISO 9660 primary volume descriptor and El Torito boot record;
- for ISO 9660 images, walks the root directory and `sources/` directory extents to detect Windows installer files;
- returns an `ImageAnalysis` with a kind (`RAW_IMAGE`, `HYBRID_ISO`, `PURE_ISO`, `WINDOWS_ISO`, `COMPRESSED`, `UNKNOWN`), human-readable headline, summary, findings with severity and key/value details.

### Flash engine

`FlashEngine` is synchronous, Android-free Kotlin and runs on `Dispatchers.IO`. For each run it:

1. validates image size against the device and pads chunks to the logical block size;
2. streams the source through SHA-256 while writing via `BlockDevice.write`;
3. optionally zeroes the aligned tail;
4. optionally flushes, reopens the source, reads every block back and compares it byte-for-byte;
5. flushes, reports duration and average throughput, and returns the SHA-256.

It checks a cooperative cancellation flag between chunks, flushes best-effort on cancellation and throws `FlashCancelledException`. A mismatch throws `VerificationException(offset)` with the first differing byte.

## Project layout

```text
app/src/main/java/com/powerboot/app/
  MainActivity.kt                 edge-to-edge, keep-screen-on during flashing
  PowerBootApp.kt                 scaffold, bottom bar, pickers, snackbars
  core/                           pure Kotlin, JVM-tested
    Formatters.kt
    BlockDevice.kt
    FlashEngine.kt
    ScsiBotProtocol.kt            CBW / CSW framing
    ScsiCommands.kt               CDB builders + response parsers
    ImageClassifier.kt            safe image classification
  data/
    UsbDriveRepository.kt         discovery, permissions, interface matching
    MassStorageBlockDevice.kt     Bulk-Only Transport + SCSI block device
    ImageRepository.kt            SAF streams, positioned reads, SHA-256
  ui/
    MainViewModel.kt              state machine, broadcasts, flashing job
    UiModels.kt                   UI state + setup validation
    components/CommonUi.kt        theme primitives and shared components
    screens/                      Create / Flash / Activity / About
    theme/                        Color.kt, Theme.kt
app/src/test/java/...             JVM unit tests + Robolectric / Roborazzi UI tests
docs/DEVICE_TESTING.md            manual QA checklist
docs/screenshots/                 rendered preview captures
dist/PowerBoot-1.0.0-debug.apk    installable debug build
dist/PowerBoot-1.0.0-release.apk  R8-minified build (debug-key signed for local use)
```

## Tests

```bash
./gradlew testDebugUnitTest
# optional: refresh the rendered preview screenshots in docs/screenshots
./gradlew recordRoborazziDebug --tests "com.powerboot.app.ui.*ScreenshotTest"
```

- `FlashEngineTest` — writes, pads, verifies, tail-clears, handles 4096-byte sectors, rejects empty/oversized images, detects readback mismatches at the right offset, handles cancellation and short sources, and injects a clock for speed checks.
- `ScsiCommandsTest` / `ScsiBotProtocolTest` — CBW/CSW layouts, byte order, LBA/transfer-length encoding, INQUIRY/capacity/sense parsing, 2 TiB sentinel and validation failures.
- `ImageClassifierTest` — synthetic ISO 9660 images with/without hybrid MBR, El Torito, Windows installer tree detection, raw GPT/MBR images, compressed files, unknown/corrupt/empty files.
- `FormattersTest` and `UiModelsTest` — size/time/speed formatting and every setup blocker path.
- `MainActivityTest` — launches the real exported Activity (theme, edge-to-edge setup and default ViewModel factory) under Robolectric and checks bottom navigation into About.
- `PowerBootScreenshotTest` — launches the real app shell and `MainViewModel` under Robolectric, asserts drive-empty state, tabs through Activity and About, returns to Create, and renders preview captures.
- `CreateScreenScreenshotTest` / `ProgressScreenScreenshotTest` — render the complete ready setup, progress ring and stage timeline, and success result from deterministic sample states. The PNGs live in `docs/screenshots/`.

The 47 tests, `lintDebug`, and both debug and release APK builds have been run in this environment with JDK 17 and Android SDK 35. Robolectric runs on the JVM; it validates the Compose UI tree and rendering but does **not** replace testing against real USB hardware. See the device checklist.

## Credits, licence and disclaimer

PowerBoot is **inspired by [Rufus](https://github.com/pbatard/rufus)**, the reliable USB formatting utility for Windows created by Pete Batard and contributors. The overall flow — drive, image, confirmation, flash, verify, log — is deliberately familiar.

This is an independent project. It is **not affiliated with or endorsed by the Rufus project**, and contains no Rufus source code, icons or artwork. “Rufus” is used only to credit and describe the original project.

PowerBoot 1.0.0 — Copyright © 2026 PowerBoot contributors.

This program is free software: you can redistribute it and/or modify it under the terms of the **GNU General Public License** as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version. It is distributed **WITHOUT ANY WARRANTY**; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See [LICENSE](LICENSE) for the full text, also bundled in the app under “About → View GPL-3.0 licence & notices”.

Flashing replaces the partition table and data on the target drive. Use a drive whose contents you can lose.
