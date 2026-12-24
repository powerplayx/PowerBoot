# PowerBoot

**A Rufus-inspired bootable USB creator for Android — written in Kotlin with Jetpack Compose and a dark navy / electric-blue theme.**

PowerBoot brings two ways to prepare a bootable USB drive from a phone or tablet with USB On-The-Go:

1. **Single image** — write one raw disk image or hybrid ISO directly to the drive, then verify it.
2. **Ventoy multi-ISO** — install Ventoy 1.1.19's boot chain and an exFAT data partition, then copy the ISO files you selected straight into that partition. One drive boots from a menu of as many ISOs as you like — no need to find or mount the second partition on Android.

It talks to USB mass-storage drives through Android's USB host APIs using the SCSI transparent command set over Bulk-Only Transport (BOT) — no root, no native library and no desktop PC.

> **Scope, honestly:** this is an independent Android adaptation, not a line-for-line port of Rufus. Rufus relies on Windows APIs for general filesystem formatting, ISO extraction and bootloader installation. PowerBoot offers a robust **single-image raw-write mode** and a deliberately scoped **Ventoy 1.1.19 installer** (MBR/GPT, exFAT data partition, official VTOYEFI image) with **direct exFAT ISO copying**. It does not implement general-purpose formatting or a general bootloader toolkit. See [Limitations](#limitations).

## Highlights

| | |
|---|---|
| **Two modes** | Choose **Single image** or **Ventoy multi-ISO** at the top of the Create screen. Switching modes before starting never changes the drive. |
| **Target drive** | Finds USB mass-storage interfaces (class 8, subclass 6, protocol `0x50`), asks Android for USB permission, then probes with `TEST UNIT READY`, `INQUIRY` and `READ CAPACITY(10/16)`. |
| **Single image** | Uses Android's document picker (SAF) and inspects the image without loading it into memory: raw `.img/.raw/.dd/.bin/.wic` files and hybrid ISOs are accepted; optical-only ISOs, official Windows ISOs, compressed files and virtual disks are blocked with an explanation. The ISO 9660 tree is checked for `sources/install.wim` / `install.esd`. |
| **Write & verify** | Streams the image to the drive with SCSI `WRITE(10/16)`, optionally zeroes the tail, then optionally reads every byte back with `READ(10/16)`, compares it with the source and reports SHA-256. |
| **Ventoy mode** | Installs **Ventoy 1.1.19** (bundled official files, SHA-256 checked at runtime) using MBR or GPT: writes the GRUB boot code and `core.img`, builds a 32 MiB **VTOYEFI** partition from the official `ventoy.disk.img`, and creates the exFAT **Ventoy** data partition. Works on 512-byte-sector drives; use GPT for drives over 2 TB. |
| **ISO queue** | In Ventoy mode tap **Add ISOs** and multi-select `.iso` files before installing. PowerBoot validates that they fit, then after VTOYEFI is written it copies them directly into the exFAT Ventoy partition — directory entries, allocation bitmap and contiguous file clusters included. Remove any item from the list before starting. |
| **After Ventoy install** | The selected ISOs are already on the Ventoy partition. Unplug the drive, boot the PC and choose one from Ventoy's boot menu. Android doesn't need to mount the second partition; to add more ISOs later, copy them onto the Ventoy partition from a PC. |
| **Safety** | USB permission is requested per drive; the primary action requires an explicit confirmation dialog and a checked “I understand…” box; progress screens ask before stopping and keep the screen awake. |
| **Activity log** | Timestamped in-memory session log with levels, exportable as a `.txt` file through the system save dialog. |
| **Design** | Jetpack Compose Material 3, custom navy / electric-blue dark theme, custom progress ring, responsive single-column layout, and a USB flash-drive vector adaptive icon (plus a matching monochrome icon and in-app brand mark). |
| **Privacy** | No `INTERNET` permission, no telemetry, no ads, no analytics. Images and ISOs never leave the phone. |

## Screens

- **Create** — choose a method → target drive → single boot image + flash options, or Ventoy setup + ISO file queue + partition style → confirm → start.
- **Progress** — overall progress ring, current stage, speed / elapsed / remaining, stage timeline, stop confirmation.
- **Result** — verified raw-write summary with SHA-256, or a Ventoy success summary listing the copied ISOs with next steps and Secure Boot notes; failures include recovery guidance.
- **Activity** — newest-first timestamped log, save and clear.
- **About** — capabilities, limits, Rufus/Ventoy attribution, GPL-3.0 licence and notices.

## Preview

![PowerBoot UI overview: single-image flow and Ventoy multi-ISO flow](docs/screenshots/overview.png)

These images are rendered from the real Jetpack Compose screens by the Robolectric UI tests (not mockups or Photoshop). Individual captures: [single-image setup](docs/screenshots/create-ready.png), [Ventoy setup](docs/screenshots/create-ventoy.png), [empty state](docs/screenshots/home-empty.png), [single-image progress](docs/screenshots/progress-writing.png), [single-image success](docs/screenshots/result-success.png), [Ventoy progress](docs/screenshots/ventoy-progress.png), [Ventoy success](docs/screenshots/ventoy-result.png) and [About](docs/screenshots/about.png). The tall Create captures show the whole vertically scrolling page at once.

### Verified on a real device

![PowerBoot running on a Xiaomi Pad 5](docs/screenshots/mi-pad-5.png)

On 2026-12-24 **PowerBoot 1.2.1** was installed and launched on a **Xiaomi Pad 5 (`21051182G`, Android 13)**. The screenshot above is that build showing the new **USB flash-drive brand mark**. Earlier that day, PowerBoot 1.2.0 (the same app functionality without the icon refresh) queued two real ISOs through Android's document picker: `ubuntu-26.04.1-desktop-amd64.iso` (6.04 GB) and `Win11_25H2_English_x64_v2.iso` (7.89 GB), both from the tablet's Downloads folder. The Kingston DataTraveler 3.0 (28.9 GB, 512-byte sectors) was detected after retrying a read-only probe, and the preview calculated 28.8 GB exFAT Ventoy data, 32.0 MB VTOYEFI, 2 ISO files / 13.9 GB to copy and 14.9 GB free after copying. **No write was started and the USB drive was not modified**; actual single-image flashing, Ventoy installation with ISO copying and boot-from-USB still need the [device testing checklist](docs/DEVICE_TESTING.md).

## Requirements

- Android 8.0 (API 26) or newer.
- A phone or tablet with USB host (OTG) support and a suitable USB-C / micro-USB OTG adapter.
- A USB flash drive, USB card reader with a card inserted, or a USB SSD enclosure that exposes the **SCSI transparent command set over Bulk-Only Transport** (`class 8 / subclass 6 / protocol 0x50`). UAS-only SSDs, hubs, docks and optical drives are not supported.
- **Single image:** a raw disk image or a **hybrid** ISO. For example Ubuntu, Fedora, Linux Mint, Debian hybrid ISOs, Raspberry Pi OS `.img`, Armbian `.img` or similar raw-writable images.
- **Ventoy mode:** a drive with 512-byte logical sectors and at least 64 MB of capacity. MBR works up to 2 TB; use GPT for larger drives. Selected `.iso` files must fit in the free space on the Ventoy data partition. You can install with no ISOs and add them later from a PC. You also need a PC that can boot from USB.

## Build

Prerequisites: **JDK 17**, **Android SDK Platform 35**, **Build-Tools 35.0.0** (the Android Gradle Plugin also uses 34.0.0 and can install it automatically). The Gradle wrapper pins Gradle 8.11.1.

```bash
# Point Gradle at your Android SDK (or create local.properties with sdk.dir=...)
export ANDROID_HOME=/path/to/android-sdk

./gradlew testDebugUnitTest        # 60 JVM + Robolectric tests
./gradlew assembleDebug
```

On Windows use `gradlew.bat`. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`; copies of the built artifacts are provided at `dist/PowerBoot-1.2.1-debug.apk` and `dist/PowerBoot-1.2.1-release.apk`. The release APK is R8-minified and signed with the debug keystore for local installation; it bundles the official Ventoy boot assets. See [Build size](#build-size) below for current sizes.

Install on a connected phone:

```bash
adb install -r dist/PowerBoot-1.2.1-debug.apk
```

A release build can be produced with `./gradlew assembleRelease`. For local convenience the release build type is signed with the debug keystore; **replace that with a private release keystore before publishing** (see `app/build.gradle.kts`). R8 shrinking is enabled for release.

## Usage

### Choose a method

At the top of **Create**, pick **Single image** or **Ventoy multi-ISO**. Connect the USB drive through an OTG adapter, tap it and allow Android's USB-access prompt. PowerBoot reads the drive's capacity and sector size; with one drive it is selected automatically once accessible.

### Single image

1. Tap **Choose an ISO or IMG** and pick your image. Read the classification card:
   - green **RAW-WRITABLE** means it can be flashed;
   - red **BLOCKED** explains why it can't (for example an official Windows ISO, a non-hybrid ISO or a compressed file).
2. Optionally tap **SHA-256** to hash the image first.
3. Leave **Verify after writing** on for the safest result. **Clear tail boot signatures** is useful when the image is smaller than the drive.
4. Tap **Flash drive**, read the confirmation, tick “I understand…”, then **Erase & flash**.
5. Keep PowerBoot in the foreground and the cable connected until the result screen appears. You can stop, but the drive will be incomplete.
6. On success, unplug the drive and boot your PC from it. If Android doesn't remount the drive afterwards, reconnect it or reboot the phone.

### Ventoy multi-ISO

1. Select **Ventoy multi-ISO** at the top of Create and connect the target USB drive.
2. Under **ISO FILES TO COPY**, tap **Add ISOs** and multi-select the `.iso` files you want on the drive. You can add more in another batch or remove any file with its **×** button before starting. The list shows each name and size plus the total.
3. Choose the partition style: **MBR** (default; wide BIOS/UEFI compatibility, up to 2 TB) or **GPT** (modern UEFI and drives over 2 TB).
4. Check the preview: the exFAT **Ventoy** data partition takes the rest of the drive, a 32 MB **VTOYEFI** partition holds Ventoy 1.1.19's boot files, and the preview shows how many ISO bytes will be copied and how much free space remains. If the files don't fit, the action is disabled with an explanation.
5. Tap **Install Ventoy & copy N ISOs** (or **Install Ventoy** if no ISOs are selected), read the confirmation, tick “I understand…”, then **Erase & install**. Keep the app open and the cable connected.
6. After the exFAT structures and **VTOYEFI** are written, the progress screen runs **Copying ISO files**, showing which file is being copied and the running total. Your selected ISOs land directly in the Ventoy partition, so you never need to find or mount the second partition on Android.
7. When the result says **Multi-ISO drive ready**, it lists the copied ISO files. Unplug the drive, boot the target PC, pick the USB drive in the firmware boot menu, then choose an ISO from Ventoy's menu. On a Secure Boot PC, the first boot may ask you to enroll Ventoy's key in MOK Manager.
8. To add more ISOs later, copy them from a PC onto the exFAT partition labelled **Ventoy**. No reformatting is needed for each new ISO. Installing with no ISOs selected still works; the result includes the steps for copying them later.

The [device testing checklist](docs/DEVICE_TESTING.md) has a manual QA matrix, sample images and expected log output. More details on the Ventoy layout and bundle provenance are in [docs/VENTOY.md](docs/VENTOY.md).

## Limitations

- **Single-image mode has no general filesystem formatting** (FAT32, NTFS, ext, UDF, ReFS, …) and **no ISO extraction or general bootloader installation**. Optical-only ISOs and official Microsoft Windows installation ISOs are blocked in single-image mode because a raw write would probably not boot. Use Ventoy mode or Rufus on Windows for those.
- **Ventoy mode is a fresh install only.** It erases the whole drive and does not update or repair an existing Ventoy installation in place. It copies only the `.iso` files you select before starting (multi-select supported, but not folders); to add more later, copy them from a PC into the Ventoy partition. Extracting or converting ISOs is also outside PowerBoot.
- **ISO copying is checked, not a full readback.** PowerBoot validates the declared sizes against free exFAT space, verifies that each source delivered exactly its reported length, checks the set checksum/name hash of every directory entry, and reads back each copied ISO's first 512-byte sample after syncing. It does **not** hash or read back every byte of multi-GB ISOs; check important images separately if you need end-to-end content verification.
- **File names are made exFAT-safe.** Characters `<>:"/\|?*` and control characters become `_`, trailing dots/spaces are removed, names are truncated to 255 UTF-16 code units (keeping the extension), and duplicate names get ` (2)`, ` (3)`, … suffixes. The selected original name stays visible in the queue and result, but the file on the Ventoy partition may differ slightly.
- **Ventoy mode requires 512-byte logical sectors** (native 4K drives are rejected, matching upstream Ventoy's Linux installer). It needs at least 64 MB, and MBR cannot address more than 2 TB — choose GPT there.
- **Ventoy compatibility is not guaranteed for every ISO.** ISO files can boot only if Ventoy supports them and the PC firmware is compatible. PowerBoot does not download ISOs or verify whether a particular ISO boots.
- **No compression support**: `.zip`, `.gz`, `.xz`, `.bz2`, `.7z`, `.rar`, `.zst`, `.lz4` must be extracted first. **No DMG / VHD / VHDX / VDI / VMDK conversion.**
- **No UAS-only drives, USB hubs/docks or optical drives.** Only SCSI Bulk-Only Transport is implemented; multi-LUN readers use LUN 0.
- **No background service.** Writes run while the app and its ViewModel are alive; leaving or killing the app can leave a drive incomplete. The screen is kept awake during an operation. A foreground service is a sensible next step for long writes.
- **Requires a reasonably standard USB mass-storage implementation.** Cheap or unusual bridges may time out, ignore `SYNCHRONIZE CACHE`, or return unusual sense codes. Logs and sense translation are included to help diagnose them.
- **USB writing has not yet been verified on physical OTG hardware.** The release APK is verified to install and launch on a Xiaomi Pad 5 (Android 13), and the protocol framing, command encoding, image classifier, flash/verify engine, Ventoy layout, exFAT builder and ISO-copy writer are covered by automated tests. The real USB transport and boot-from-USB results still need end-to-end validation with a physical drive.

## How it works

```
MainActivity
  └─ PowerBootApp (Compose, Material 3, dark blue theme)
       ├─ CreateScreen → mode chooser, drive, single-image or Ventoy setup
       ├─ FlashProgressScreen / FlashResultScreen       (single image)
       ├─ VentoyProgressScreen / VentoyResultScreen     (Ventoy multi-ISO)
       ├─ ActivityScreen / AboutScreen
       └─ MainViewModel  (StateFlow state machine, USB permission broadcasts)
            ├─ UsbDriveRepository ── UsbManager, UsbDeviceConnection
            │    └─ MassStorageBlockDevice ── BulkOnlyTransport ── CBW / data / CSW
            ├─ ImageRepository ── ContentResolver (SAF), SHA-256 stream
            ├─ FlashEngine (pure Kotlin) ── single-image raw write + verification
            └─ VentoyInstaller + VentoyExFatPlanner + VentoyAssets + VentoyExFatFormatter (pure Kotlin)
```

### USB data path

- **Enumeration**: `UsbManager.deviceList` is filtered to interfaces with class `USB_CLASS_MASS_STORAGE` (8), subclass 6 (SCSI transparent), protocol `0x50` (Bulk-Only Transport), with one bulk IN and one bulk OUT endpoint.
- **Open**: after permission, `openDevice()` + `claimInterface(interface, true)` detaches any kernel driver and exposes raw sectors; the interface is released and the connection closed afterwards.
- **Framing**: each command is a 31-byte Command Block Wrapper (CBW), an optional data phase, then a 13-byte Command Status Wrapper (CSW). Bulk transfers are chunked to 16 KiB and loop over partial results; the class reset + endpoint `CLEAR_FEATURE(HALT)` recovery sequence is used after stalls or phase errors.
- **Commands**: `INQUIRY`, `TEST UNIT READY`, `REQUEST SENSE`, `READ CAPACITY(10/16)`, `READ(10/16)`, `WRITE(10/16)`, `SYNCHRONIZE CACHE(10)`.
- **Probe**: waits up to ~3 s for a freshly attached drive to become ready, rejects optical peripheral types, reads capacity and block size, and validates the sector size.
- **Chunking**: `WRITE(10/16)` gets at most 2,048 blocks per command; the single-image engine normally sends 256 KiB chunks, padded to a whole number of blocks.

### Single-image flash engine

`FlashEngine` is synchronous, Android-free Kotlin and runs on `Dispatchers.IO`. For each run it:

1. validates image size against the device and pads chunks to the logical block size;
2. streams the source through SHA-256 while writing via `BlockDevice.write`;
3. optionally zeroes the aligned tail;
4. optionally flushes, reopens the source, reads every block back and compares it byte-for-byte;
5. flushes, reports duration and average throughput, and returns the SHA-256.

It checks a cooperative cancellation flag between chunks, flushes best-effort on cancellation and throws `FlashCancelledException`. A mismatch throws `VerificationException(offset)` with the first differing byte.

### Ventoy mode

Ventoy mode follows upstream Ventoy 1.1.19's Linux installer layout for 512-byte-sector drives (`INSTALL/tool/ventoy_lib.sh`):

- **MBR:** partition 1 type `0x07` starting at LBA 2048 for the exFAT data partition; partition 2 type `0xEF`, 65,536 sectors (32 MiB) for VTOYEFI. GRUB `core.img` occupies 2,047 sectors from LBA 1; `boot.img`'s first 446 bytes are the MBR boot code.
- **GPT:** protective MBR + primary GPT (LBA 1–33) + backup GPT at the end of the drive; partition 1 Microsoft Basic Data, partition 2 Microsoft Basic Data with the no-automount attribute. `core.img` is written from LBA 34 (2,014 sectors) with the GRUB block list patched to LBA 35.
- **Ventoy patches:** the boot sector's kernel-sector field and GRUB block list are patched for GPT, and fresh random disk identifiers are written just as upstream does.
- **exFAT:** `VentoyExFatFormatter` builds valid main/backup boot regions with checksums, a FAT, allocation bitmap, upcase table and root directory labelled **Ventoy**. Cluster size is 32 KiB below 32 GB and 128 KiB above.
- **VTOYEFI:** the unmodified official 32 MiB `ventoy.disk.img` is streamed to partition 2 with progress, then MBR/GPT/core/exFAT/EFI samples are read back and verified before `SYNCHRONIZE CACHE`.
- **ISO copying:** before any write, `VentoyExFatPlanner` validates that the selected ISOs fit and lays out every file in contiguous clusters flagged **NoFatChain**. The exFAT root directory is expanded automatically across a FAT-chained sequence of clusters, and each ISO gets a File + Stream Extension + File Name directory entry set with valid `SetChecksum`, `NameHash`, timestamps, `ValidDataLength`/`DataLength` and first cluster. Names are sanitized and de-duplicated; each copy writes 512 KiB chunks directly into the data partition and detects short or growing sources. After VTOYEFI finishes, the installer runs a separate **Copying ISO files** stage before syncing and verifying samples of the partition table, bootloader, exFAT directories and the first 512 bytes of each copied ISO. It does not read every ISO byte back.

All bundled Ventoy files come unmodified from the official `ventoy-1.1.19-linux.tar.gz` (archive SHA-256 `7eaa775fc5ecaef75ee81b5f0e98c976560db8e1d4032190ea8d70144da1e4a9`). `VentoyAssets` decompresses `core.img.xz` and `ventoy.disk.img.xz` on `Dispatchers.IO` and checks the decompressed SHA-256 digests against pinned values before writing anything. See [docs/VENTOY.md](docs/VENTOY.md) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for the exact hashes, layout and attribution. The exFAT builder and install sequence were adapted from [Ventoid](https://github.com/GPLaider/Ventoid) (GPL-3.0-only); Ventoy remains the work of the Ventoy project.

## Project layout

```text
app/src/main/java/com/powerboot/app/
  MainActivity.kt                 edge-to-edge, keep-screen-on during operations
  PowerBootApp.kt                 scaffold, bottom bar, pickers, snackbars
  core/                           pure Kotlin, JVM-tested
    Formatters.kt
    BlockDevice.kt
    FlashEngine.kt                single-image raw write + verification
    VentoyInstaller.kt            MBR/GPT + bootloader + exFAT + VTOYEFI install
    VentoyExFatFormatter.kt       exFAT bare-metal formatter for Ventoy's data partition
    VentoyExFatPlanner.kt         ISO space validation, name/entry sets, cluster allocation
    ScsiBotProtocol.kt            CBW / CSW framing
    ScsiCommands.kt               CDB builders + response parsers
    ImageClassifier.kt            safe image classification
  data/
    UsbDriveRepository.kt         discovery, permissions, interface matching
    MassStorageBlockDevice.kt     Bulk-Only Transport + SCSI block device
    ImageRepository.kt            SAF streams, positioned reads, SHA-256
    VentoyAssets.kt               pinned-hash loader for bundled Ventoy files
  ui/
    MainViewModel.kt              state machine, broadcasts, single/Ventoy jobs
    UiModels.kt                   UI state, modes, setup validation
    components/CommonUi.kt        theme primitives and shared components
    screens/                      Create / Flash / Ventoy / Activity / About
    theme/                        Color.kt, Theme.kt
app/src/main/assets/ventoy/       official Ventoy 1.1.19 files + provenance/readme
app/src/test/java/...             JVM unit tests + Robolectric / Roborazzi UI tests
docs/VENTOY.md                    Ventoy layout, hashes and post-install steps
docs/DEVICE_TESTING.md            manual QA checklist
docs/screenshots/                 rendered preview captures + real Mi Pad 5 photo
dist/PowerBoot-1.2.1-debug.apk    installable debug build
dist/PowerBoot-1.2.1-release.apk  R8-minified build (debug-key signed for local use)
THIRD_PARTY_NOTICES.md            Ventoy / Ventoid / XZ attribution
```

## Tests

```bash
./gradlew testDebugUnitTest
# optional: refresh the rendered preview screenshots in docs/screenshots
./gradlew recordRoborazziDebug --tests "com.powerboot.app.ui.*ScreenshotTest"
```

- `FlashEngineTest` — writes, pads, verifies, tail-clears, handles 4096-byte sectors, rejects empty/oversized images, detects readback mismatches, handles cancellation and short sources, and injects a clock for speed checks.
- `ScsiCommandsTest` / `ScsiBotProtocolTest` — CBW/CSW layouts, byte order, LBA/transfer-length encoding, INQUIRY/capacity/sense parsing, 2 TiB sentinel and validation failures.
- `ImageClassifierTest` — synthetic ISO 9660 images with/without hybrid MBR, El Torito, Windows installer tree detection, raw GPT/MBR images, compressed files, unknown/corrupt/empty files.
- `VentoyInstallerTest` — MBR/GPT layout math and 4K alignment, drive-fit rejection cases, exFAT boot checksum/FAT/root directory checks, full MBR and GPT installs against an in-memory device (partition entries, GPT CRCs/backup table, GRUB patches, 32 MiB VTOYEFI placement, exFAT label), and cancellation.
- `VentoyExFatPlannerTest` — empty plans, contiguous allocation, exFAT-safe and unique names, 255-unit truncation, space rejection, 350-file root-directory expansion across clusters, directory entry types/flags, name hash, set checksum and timestamps.
- `VentoyIsoInstallTest` — full installs with two differently sized ISOs and with 350 small ISOs spanning two root clusters, verifying directory entries, allocation bitmap, root FAT chain, exact file bytes and zero padding; cancellation during copy, short sources and oversized ISO prechecks.
- `VentoyAssetsTest` — Robolectric test that loads the real bundled assets, decompresses the `.xz` images and checks their official SHA-256 digests and Secure Boot markers.
- `FormattersTest` and `UiModelsTest` — size/time/speed formatting, single-image blockers, and Ventoy-mode fit/blocker paths including ISO queue space validation.
- `MainActivityTest` — launches the real exported Activity (theme, edge-to-edge setup and default ViewModel factory) under Robolectric and checks bottom navigation into About.
- `PowerBootScreenshotTest`, `CreateScreenScreenshotTest`, `ProgressScreenScreenshotTest`, `VentoyCreateScreenshotTest`, `VentoyProgressScreenshotTest`, `VentoyResultScreenshotTest` — real app-shell navigation plus deterministic renders of the single-image and Ventoy setup/progress/result screens. `VentoyCreateInteractionTest` clicks the ISO remove/add controls and checks the multi-ISO confirmation, its ISO list and the acknowledgement requirement. The PNGs live in `docs/screenshots/`.

The 73 tests, `lintDebug`, and debug/release APK builds are run in this environment with JDK 17 and Android SDK 35. Robolectric runs on the JVM; it validates the Compose UI tree and rendering but does **not** replace testing against real USB hardware. See the device checklist.

## Build size

| Artifact | Size | Notes |
|---|---|---|
| [PowerBoot-1.2.1-release.apk](dist/PowerBoot-1.2.1-release.apk) | 15.0 MB (14.4 MiB) | R8-minified/shrunk; debug-key signed for local installation; includes the Ventoy 1.1.19 assets |
| [PowerBoot-1.2.1-debug.apk](dist/PowerBoot-1.2.1-debug.apk) | 30.8 MB (29.3 MiB) | Debug signing and full Compose tooling |

The `.xz` Ventoy assets add roughly 14 MB to both variants; they are decompressed and SHA-256 checked in memory only when Ventoy mode is used.

## Credits, licence and disclaimer

PowerBoot is **inspired by [Rufus](https://github.com/pbatard/rufus)**, the reliable USB formatting utility for Windows created by Pete Batard and contributors. The overall flow — drive, image, confirmation, write, verify, log — is deliberately familiar.

Ventoy mode uses **[Ventoy](https://github.com/ventoy/Ventoy) 1.1.19** by the Ventoy project and contributors (GPL-3.0). The bundled boot files are unmodified official release assets. PowerBoot is independent and is **not affiliated with or endorsed by** the Ventoy project.

The exFAT layout builder and install sequence were adapted from **[Ventoid](https://github.com/GPLaider/Ventoid)** (GPL-3.0-only), copyright Ventoid contributors. XZ decompression uses [XZ for Java](https://tukaani.org/xz/java.html) (public domain). See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for details.

PowerBoot is also **not affiliated with or endorsed by the Rufus project**, and contains no Rufus source code, icons or artwork. “Rufus” is used only to credit and describe the original project.

PowerBoot 1.2.1 — Copyright © 2026 PowerBoot contributors.

This program is free software: you can redistribute it and/or modify it under the terms of the **GNU General Public License** as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version. It is distributed **WITHOUT ANY WARRANTY**; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See [LICENSE](LICENSE) for the full text, also bundled in the app under “About → View GPL-3.0 licence & notices”.

Writing or installing a Ventoy layout replaces the partition table and data on the target drive. Use a drive whose contents you can lose.
