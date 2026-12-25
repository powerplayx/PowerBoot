# PowerBoot

**A Rufus-inspired bootable USB creator for Android — written in Kotlin with Jetpack Compose and a dark navy / electric-blue theme.**

PowerBoot brings **four ways to boot a PC** from a phone or tablet — two mature USB-drive modes and two experimental direct-from-phone modes:

1. **Single image** — write one raw disk image or hybrid ISO directly to the drive, then verify it.
2. **Ventoy multi-ISO** — install Ventoy 1.1.19's boot chain and an exFAT data partition, then copy the ISO files you selected straight into that partition. One drive boots from a menu of as many ISOs as you like — no need to find or mount the second partition on Android.
3. **Phone USB drive** *(experimental, root only)* — expose one ISO as a read-only USB CD-ROM or one IMG as a read-only USB disk through Android's USB gadget. The PC sees the phone itself as the boot drive. Requires root and kernel ConfigFS mass-storage support; stock phones can't use it.
4. **Network boot** *(experimental, no root)* — serve one ISO or IMG plus official iPXE UEFI boot files over the local Wi-Fi/hotspot. A UEFI PC with HTTP Boot / Network Boot fetches the boot program from a URL shown by the app and iPXE tries to SAN-boot the file. No USB cable or root; compatibility is limited.

It talks to USB mass-storage drives through Android's USB host APIs using the SCSI transparent command set over Bulk-Only Transport (BOT) — no root, no native library and no desktop PC.

> **Scope, honestly:** this is an independent Android adaptation, not a line-for-line port of Rufus. Rufus relies on Windows APIs for general filesystem formatting, ISO extraction and bootloader installation. PowerBoot offers a robust **single-image raw-write mode** and a deliberately scoped **Ventoy 1.1.19 installer** (MBR/GPT, exFAT data partition, official VTOYEFI image) with **direct exFAT ISO copying**. The two direct-from-phone modes are **experimental**: Phone USB needs root and suitable kernel gadget support; Network boot depends on the PC's UEFI HTTP Boot/iPXE support and on the image containing a UEFI-bootable layout. It does not implement general-purpose formatting, legacy BIOS PXE or a general bootloader toolkit. See [Limitations](#limitations).

## Highlights

| | |
|---|---|
| **Four modes** | Choose **Single image**, **Ventoy multi-ISO**, **Phone USB drive** or **Network boot** at the top of Create. The first two need a USB drive; the last two boot directly from a file on the phone (with the prerequisites below). Switching modes before starting never changes the drive. |
| **Target drive** | Finds USB mass-storage interfaces (class 8, subclass 6, protocol `0x50`), asks Android for USB permission, then probes with `TEST UNIT READY`, `INQUIRY` and `READ CAPACITY(10/16)`. |
| **Single image** | Uses Android's document picker (SAF) and inspects the image without loading it into memory: raw `.img/.raw/.dd/.bin/.wic` files and hybrid ISOs are accepted; optical-only ISOs, official Windows ISOs, compressed files and virtual disks are blocked with an explanation. The ISO 9660 tree is checked for `sources/install.wim` / `install.esd`. |
| **Write & verify** | Streams the image to the drive with SCSI `WRITE(10/16)`, optionally zeroes the tail, then optionally reads every byte back with `READ(10/16)`, compares it with the source and reports SHA-256. |
| **Ventoy mode** | Installs **Ventoy 1.1.19** (bundled official files, SHA-256 checked at runtime) using MBR or GPT: writes the GRUB boot code and `core.img`, builds a 32 MiB **VTOYEFI** partition from the official `ventoy.disk.img`, and creates the exFAT **Ventoy** data partition. Works on 512-byte-sector drives; use GPT for drives over 2 TB. |
| **ISO queue** | In Ventoy mode tap **Add ISOs** and multi-select `.iso` files before installing. PowerBoot validates that they fit, then after VTOYEFI is written it copies them directly into the exFAT Ventoy partition — directory entries, allocation bitmap and contiguous file clusters included. Remove any item from the list before starting. |
| **After Ventoy install** | The selected ISOs are already on the Ventoy partition. Unplug the drive, boot the PC and choose one from Ventoy's boot menu. Android doesn't need to mount the second partition; to add more ISOs later, copy them onto the Ventoy partition from a PC. |
| **Phone USB drive** *(root, experimental)* | Checks for root, an Android USB gadget at `/config/usb_gadget`, a UDC and ConfigFS mass-storage support. With the user's root manager, attaches the selected file as read-only `mass_storage.pb0`: ISO → virtual USB CD-ROM, IMG → virtual USB disk. Keeps normal USB functions restored on stop. Not usable on the unrooted Mi Pad 5. |
| **Network boot** *(no root, experimental)* | Serves the selected ISO/IMG, official iPXE 2.0.0 UEFI/Secure Boot files and generated iPXE scripts from a local HTTP server with Range support. The PC's UEFI HTTP Boot fetches iPXE from a phone LAN URL; iPXE then tries to SAN-boot the file. UEFI only, no legacy BIOS PXE; optical-only ISOs and many Windows ISOs may fail. |
| **Safety** | USB permission is requested per drive; the primary action requires an explicit confirmation dialog and a checked “I understand…” box; progress screens ask before stopping and keep the screen awake. |
| **Activity log** | Timestamped in-memory session log with levels, exportable as a `.txt` file through the system save dialog. |
| **Design** | Jetpack Compose Material 3, custom navy / electric-blue dark theme, custom progress ring, responsive single-column layout, and a USB flash-drive vector adaptive icon (plus a matching monochrome icon and in-app brand mark). |
| **Privacy** | No telemetry, no ads, no analytics. PowerBoot requests the `INTERNET` permission **only** because the experimental Network boot mode needs to open a local HTTP server; it makes no outbound internet requests, and the server runs only after you tap Start. Images/ISOs are never uploaded anywhere. |

## Screens

- **Create** — choose a method → for USB modes pick a target drive and the single-image/Ventoy setup; for **Phone USB drive** check root support and choose an ISO/IMG; for **Network boot** choose an ISO/IMG and check the phone's Wi-Fi address → Start.
- **Progress** — overall progress ring, current stage, speed / elapsed / remaining, stage timeline, stop confirmation.
- **Result** — verified raw-write summary with SHA-256, or a Ventoy success summary listing the copied ISOs with next steps and Secure Boot notes; failures include recovery guidance.
- **Direct-boot active screens** — for Phone USB: the file/mode and stop button; for Network boot: all four UEFI boot URLs (x86-64/ARM64 × Secure Boot on/off) and stop button.
- **Activity** — newest-first timestamped log, save and clear.
- **About** — capabilities, limits, Rufus/Ventoy attribution, GPL-3.0 licence and notices.

## Preview

![PowerBoot UI overview: single image, Ventoy multi-ISO, Phone USB drive and Network boot](docs/screenshots/overview.png)

These images are rendered from the real Jetpack Compose screens by the Robolectric UI tests (not mockups or Photoshop). Individual captures: [single-image setup](docs/screenshots/create-ready.png), [Ventoy setup](docs/screenshots/create-ventoy.png), [Phone USB setup](docs/screenshots/create-phone-usb.png), [Network boot setup](docs/screenshots/create-network.png), [empty state](docs/screenshots/home-empty.png), [single-image progress](docs/screenshots/progress-writing.png), [single-image success](docs/screenshots/result-success.png), [Ventoy progress](docs/screenshots/ventoy-progress.png), [Ventoy success](docs/screenshots/ventoy-result.png), [Phone USB active](docs/screenshots/phone-usb-active.png), [Network boot active](docs/screenshots/network-boot-active.png) and [About](docs/screenshots/about.png). The tall Create captures show the whole vertically scrolling page at once.

### Verified on a real device

![PowerBoot 1.3.0 showing its four boot modes on a Xiaomi Pad 5](docs/screenshots/mi-pad-5.png)

On 2026-12-24 **PowerBoot 1.3.0** (debug build, versionCode 5) was installed and launched on a **Xiaomi Pad 5 (`21051182G`, Android 13, unrooted)**. The screenshot above is that build showing the new four-mode chooser: Single image, Ventoy multi-ISO, Phone USB drive and Network boot.

- **Phone USB drive on the real unrooted tablet:** tapping **Check root & USB support** correctly reported **“Phone USB drive isn't available on this phone — Root access isn't available on this phone”** with the explanation that `su` can't be run. No root prompt, USB change or crash occurred. See [the captured screen](docs/screenshots/mi-pad-5-phone-usb.png). The root-gadget start/stop path itself could not be run without root.
- **Network boot on the real tablet, verified from a PC on the same Wi-Fi:** selected the actual `ubuntu-26.04.1-desktop-amd64.iso` from Downloads through the picker and started the server at `http://192.168.1.114:8080`. From the PC I fetched the status page, `/x86_64/autoexec.ipxe` (chained `http://192.168.1.114:8080/boot.ipxe`), `/boot.ipxe` (`sanboot http://192.168.1.114:8080/image`), and `/x86_64/ipxe.efi` (SHA-256 matched the pinned iPXE file). `HEAD /image` returned `Content-Length: 6482409472`; `Range: bytes=1048576-1049600` returned `206` with 1,025 bytes and the correct `Content-Range`; `Range: bytes=-512` returned `206` with 512 bytes. Pressing Back stopped the server (`Network boot server stopped.` in logcat) and the port stopped answering. **No PC was actually booted from iPXE** in this check, and no USB drive was written.

Earlier on the same day, PowerBoot 1.2.0 had queued two real ISOs through Android's picker (`ubuntu-26.04.1-desktop-amd64.iso`, 6.04 GB, and `Win11_25H2_English_x64_v2.iso`, 7.89 GB) and successfully probed a Kingston DataTraveler 3.0 (28.9 GB, 512-byte sectors) for Ventoy; no USB write was started then either. Actual single-image flashing, Ventoy installation, a real root USB-gadget mount and PC boot from both direct modes still need the [device testing checklist](docs/DEVICE_TESTING.md).

### Verified on an HONOR PTP-N49 (Android 17)

![PowerBoot 1.3.0 on an HONOR PTP-N49 running Android 17](docs/screenshots/honor-ptp-n49.png)

On 2026-12-24 the published **PowerBoot 1.3.0 release APK** (SHA-256 `8a58c3a71bea94fe5f21cfc051e887c73c4fc05c77c78b0fde9a658ce6c253da`) was installed on an **HONOR PTP-N49** running **Android 17 (SDK 37)**, build `PTP-N49 11.0.0.140(C901E3)`, kernel `6.6.118-android15`, screen 1280×2800. I pulled the installed base APK and confirmed its SHA-256 matches the release exactly; PowerBoot launched and rendered the four-mode chooser at this phone's resolution without crashes or ANRs.

- **Phone USB drive:** tapping **Check root & USB support** correctly showed **“Phone USB drive isn't available on this phone — Root access isn't available on this phone”** ([captured screen](docs/screenshots/honor-ptp-n49-phone-usb.png)). The device is an unrooted `user` build with a locked bootloader and no `su`. `/proc/config.gz` on this Honor shows `CONFIG_USB_GADGET=y`, `CONFIG_USB_CONFIGFS=y`, `CONFIG_USB_CONFIGFS_MASS_STORAGE=y`, `CONFIG_USB_F_MASS_STORAGE=y` and `CONFIG_USB_CONFIGFS_F_FS=y`; Android's `sys.usb.config`/state there reports `hisuite,mtp,mass_storage`. So the kernel advertises mass-storage gadget support (and Honor's stock USB state includes a mass-storage name), but without root an ordinary app still cannot attach the selected ISO/IMG. The rooted start/stop path remains untested.
- **Network boot:** selected the real **`archlinux-2026.01.01-x86_64.iso`** (1,538,670,592 bytes) from the phone's `Download/iso` folder via Honor's document picker and started the server at **`http://192.168.1.120:8080`** ([active screen](docs/screenshots/honor-ptp-n49-network.png)). From a PC on the same Wi-Fi: `/`, `/x86_64/autoexec.ipxe`, `/boot.ipxe` generated correctly for that address; the served `x86_64/ipxe.efi`, `x86_64-sb/shimx64.efi` and `arm64-sb/shimaa64.efi` hashes matched the pinned iPXE assets; `HEAD /image` returned `Content-Length: 1538670592`; `Range: bytes=1048576-1050623` returned `206` with 2,048 bytes and the correct `Content-Range`, and those bytes matched an independent on-device `dd` read exactly (both SHA-256 `781e8dce25552bdcdae6130cbb0b97e48350389dcf3522b0ef6e11ff26fd08b3`). Pressing Back stopped the server and the port stopped answering. **No PC was booted through iPXE and no USB drive was written.**

- **Ventoy write and boot (user-run; independently checked):** after the Honor's OTG port finally enumerated a Kingston DataTraveler 3.0, the user built a Ventoy USB with PowerBoot 1.3.0 on the Honor. Android mounted the Ventoy data volume and I read back three ISOs — **`Win10_22H2_English_x64v1.iso`**, **`Win11_25H2_English_x64_v2.iso`** and `cachyos-desktop-linux-261123.iso`. Full SHA-256 of both Windows files **on the Honor originals and on the Ventoy USB copies** matched each other and the official Microsoft hashes:
  - `Win10_22H2_English_x64v1.iso`: `a6f470ca6d331eb353b815c043e327a347f594f37ff525f17764738fe812852e` ✅
  - `Win11_25H2_English_x64_v2.iso`: `768984706b909479417b2368438909440f2967ff05c6a9195ed2667254e465e3` ✅

  A PC in **Legacy/CSM** mode booted the USB, entered Ventoy and reached Windows Setup for both ISOs. Windows Setup then restarted at about 70%; the USB was still connected, so the PC booted Ventoy again. This is consistent with the normal Windows first-stage reboot hitting the USB first; a completed Windows installation has **not** been verified. Remove the USB at that restart (or boot the internal disk first); Windows 11 requires UEFI, while Windows 10 also supports Legacy/CSM.

## Requirements

- Android 8.0 (API 26) or newer.
- A phone or tablet with USB host (OTG) support and a suitable USB-C / micro-USB OTG adapter.
- A USB flash drive, USB card reader with a card inserted, or a USB SSD enclosure that exposes the **SCSI transparent command set over Bulk-Only Transport** (`class 8 / subclass 6 / protocol 0x50`). UAS-only SSDs, hubs, docks and optical drives are not supported.
- **Single image:** a raw disk image or a **hybrid** ISO. For example Ubuntu, Fedora, Linux Mint, Debian hybrid ISOs, Raspberry Pi OS `.img`, Armbian `.img` or similar raw-writable images.
- **Ventoy mode:** a drive with 512-byte logical sectors and at least 64 MB of capacity. MBR works up to 2 TB; use GPT for larger drives. Selected `.iso` files must fit in the free space on the Ventoy data partition. You can install with no ISOs and add them later from a PC. You also need a PC that can boot from USB.
- **Phone USB drive:** root access (for example Magisk/KernelSU), an existing Android USB gadget under `/config/usb_gadget` or `/sys/kernel/config/usb_gadget`, a UDC, and `CONFIG_USB_CONFIGFS_MASS_STORAGE=y` (FunctionFS alone isn't implemented). The tablet's kernel supports mass storage, but the Mi Pad 5 is unrooted so this mode is unavailable there. Needs a USB **data** cable to the PC.
- **Network boot:** a UEFI PC whose firmware has an HTTP Boot / Network Boot menu that lets you enter a URL (or can be pointed at one), and a phone + PC on the same Wi-Fi network or the PC connected to the phone's hotspot. No root, no USB cable. Only UEFI (no legacy BIOS PXE). Best with a UEFI-bootable IMG or hybrid ISO.

## Build

Prerequisites: **JDK 17**, **Android SDK Platform 35**, **Build-Tools 35.0.0** (the Android Gradle Plugin also uses 34.0.0 and can install it automatically). The Gradle wrapper pins Gradle 8.11.1.

```bash
# Point Gradle at your Android SDK (or create local.properties with sdk.dir=...)
export ANDROID_HOME=/path/to/android-sdk

./gradlew testDebugUnitTest        # JVM + Robolectric tests (count is in the Tests section)
./gradlew assembleDebug
```

On Windows use `gradlew.bat`. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`; copies of the built artifacts are provided at `dist/PowerBoot-1.3.0-debug.apk` and `dist/PowerBoot-1.3.0-release.apk`. The release APK is R8-minified and signed with the debug keystore for local installation; it bundles the official Ventoy and iPXE boot assets. See [Build size](#build-size) below for current sizes.

Install on a connected phone:

```bash
adb install -r dist/PowerBoot-1.3.0-debug.apk
```

A release build can be produced with `./gradlew assembleRelease`. For local convenience the release build type is signed with the debug keystore; **replace that with a private release keystore before publishing** (see `app/build.gradle.kts`). R8 shrinking is enabled for release.

## Usage

### Choose a method

At the top of **Create**, pick **Single image**, **Ventoy multi-ISO**, **Phone USB drive** or **Network boot**. For the two USB-drive modes, connect the drive through an OTG adapter, tap it and allow Android's USB-access prompt. PowerBoot reads the drive's capacity and sector size; with one drive it is selected automatically once accessible. The two direct-from-phone modes don't need a USB drive.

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

**Windows ISOs:** Windows Setup normally restarts automatically around 70–80% to continue from the internal disk. **Unplug the USB drive when that restart happens** (or move the internal SSD/HDD/Windows Boot Manager above USB in the firmware boot order) before the PC boots again. If the USB stays connected and boots Ventoy again, that is a boot-order loop, not necessarily a failed copy. Windows 11 requires UEFI; Windows 10 also supports Legacy/CSM. On a Legacy/CSM install the target disk must use MBR.

### Phone USB drive (experimental, root required)

1. Select **Phone USB drive**. Read the root warning and tap **Check root & USB support**. This asks your root manager for access and inspects Android's USB gadget. On stock/unrooted Android it reports that root isn't available and stops here — PowerBoot never roots the phone.
2. If the check passes, tap **Choose ISO or IMG** and pick a file. An `.iso` is exposed as a **read-only USB CD-ROM**; an `.img` is exposed as a **read-only USB disk**. A raw disk IMG needs a bootable partition table; an ISO boots only if the PC's firmware can boot from a virtual CD-ROM.
3. Tap **Start phone USB drive**. PowerBoot attaches a `mass_storage.pb0` function to Android's existing USB gadget, sets it read-only, and binds it to the UDC. Keep the app open and the screen on.
4. Connect the phone to the PC with a USB **data** cable (not an OTG adapter). Open the PC boot menu and pick the phone's USB CD-ROM or USB disk, then boot from the file.
5. Return to PowerBoot and tap **Stop phone USB drive**. Normal USB functions are requested again; if USB still looks wrong, a reboot restores it. Android's MTP/ADB may disconnect while active.

This mode is **experimental and untested on rooted hardware in this project's environment**. Your Mi Pad 5 is unrooted; its kernel advertises `CONFIG_USB_CONFIGFS_MASS_STORAGE=y`, `CONFIG_USB_CONFIGFS_F_FS=y`, `CONFIG_USB_GADGET=y` and a `a600000.dwc3` UDC, but no `su` is present. PowerBoot checks all of this before offering Start and refuses cleanly when something is missing. Only ConfigFS mass storage is used — no FunctionFS backend is implemented. Vendor init may reclaim the USB gadget on some ROMs.

### Network boot (experimental, no root)

1. Connect the phone to the same Wi-Fi network as the PC, or turn on the phone's Wi-Fi hotspot and connect the PC to it. Select **Network boot**; the app shows the phone's IPv4 address. Tap **Refresh** after changing networks.
2. Tap **Choose ISO or IMG** and pick one file. This mode is experimental: it works best with a UEFI-bootable IMG or a hybrid ISO whose layout includes a UEFI boot partition. Optical-only ISOs and many Windows ISOs may fail to boot.
3. Tap **Start network boot server**. PowerBoot binds a local HTTP server (port 8080 if free, otherwise a free port) and serves:
   - official iPXE 2.0.0 `ipxe.efi` for x86-64 and ARM64, plus Secure Boot shims (`shimx64.efi`, `shimaa64.efi`) and `autoexec.ipxe` scripts from the same directories;
   - a generated `boot.ipxe` that runs `sanboot http://<phone>:<port>/image`;
   - the selected file at `/image` with HTTP `Range` support so iPXE fetches only the pieces it needs.
4. On the PC, open the **UEFI** boot menu and choose **HTTP Boot** / **Network Boot**. Enter one of the four URLs shown in the app: UEFI x86-64 or ARM64, with Secure Boot ON (shim URL) or OFF (`ipxe.efi` URL). iPXE loads automatically, fetches the boot script and tries to SAN-boot the selected image. The PC must allow entering a boot URL (or your router must be configured to point at it).
5. Keep PowerBoot open and the phone awake while the PC boots. Tap **Stop network boot server** when done (leaving the active screen also stops it).

No legacy BIOS PXE, DHCP or TFTP server is included. Secure Boot may accept the signed iPXE shim but still refuse the chosen ISO/IMG's own bootloader; disable Secure Boot on the PC if needed. Only use the server on a network you trust. PowerBoot makes no outbound network requests; the HTTP server runs only while the Network boot active screen is open.

The [device testing checklist](docs/DEVICE_TESTING.md) has a manual QA matrix, sample images and expected log output. More details on the Ventoy layout and bundle provenance are in [docs/VENTOY.md](docs/VENTOY.md).

## Limitations

- **Single-image mode has no general filesystem formatting** (FAT32, NTFS, ext, UDF, ReFS, …) and **no ISO extraction or general bootloader installation**. Optical-only ISOs and official Microsoft Windows installation ISOs are blocked in single-image mode because a raw write would probably not boot. Use Ventoy mode or Rufus on Windows for those.
- **Ventoy mode is a fresh install only.** It erases the whole drive and does not update or repair an existing Ventoy installation in place. It copies only the `.iso` files you select before starting (multi-select supported, but not folders); to add more later, copy them from a PC into the Ventoy partition. Extracting or converting ISOs is also outside PowerBoot.
- **ISO copying is checked, not a full readback.** PowerBoot validates the declared sizes against free exFAT space, verifies that each source delivered exactly its reported length, checks the set checksum/name hash of every directory entry, and reads back each copied ISO's first 512-byte sample after syncing. It does **not** hash or read back every byte of multi-GB ISOs; check important images separately if you need end-to-end content verification.
- **File names are made exFAT-safe.** Characters `<>:"/\|?*` and control characters become `_`, trailing dots/spaces are removed, names are truncated to 255 UTF-16 code units (keeping the extension), and duplicate names get ` (2)`, ` (3)`, … suffixes. The selected original name stays visible in the queue and result, but the file on the Ventoy partition may differ slightly.
- **Ventoy mode requires 512-byte logical sectors** (native 4K drives are rejected, matching upstream Ventoy's Linux installer). It needs at least 64 MB, and MBR cannot address more than 2 TB — choose GPT there.
- **Ventoy compatibility is not guaranteed for every ISO.** ISO files can boot only if Ventoy supports them and the PC firmware is compatible. PowerBoot does not download ISOs or verify whether a particular ISO boots.
- **Phone USB drive is root-only and experimental.** It needs an existing Android USB gadget, a UDC, writable ConfigFS and `CONFIG_USB_CONFIGFS_MASS_STORAGE`. FunctionFS alone isn't implemented. Root, SELinux policy and vendor init vary by ROM, so the gadget setup may be overwritten or refused. It has not been exercised on a rooted device in this environment (the Mi Pad 5 has no root); only its detection and script generation are tested. PowerBoot never roots a phone, and only attaches the file read-only. An ISO appears as USB CD-ROM and an IMG as USB disk — not every firmware can boot from those.
- **Network boot is experimental.** It needs a UEFI PC with an HTTP Boot / Network Boot menu that accepts a URL (or equivalent DHCP/router setup) and a phone and PC on the same Wi-Fi/hotspot. No legacy BIOS PXE, DHCP or TFTP server is included. iPXE SAN boot over HTTP works best with a UEFI-bootable IMG or hybrid ISO; optical-only ISOs, many Windows ISOs and images without a UEFI-bootable layout may fail. Secure Boot can refuse the image's own bootloader. End-to-end PC boot has not been verified in this environment; the HTTP server, Range handling, generated scripts and asset integrity are covered by JVM tests. Only use it on a network you trust.
- **`INTERNET` permission is for the local Network boot server only.** PowerBoot has no ads, analytics or telemetry and makes no outbound internet requests. The permission is required to bind a listening socket; the server runs only after you tap Start in Network boot and stops when you leave the active screen. Images are served only to clients that can reach the phone's local IP/port. Phone USB needs no network permission.
- **No compression support**: `.zip`, `.gz`, `.xz`, `.bz2`, `.7z`, `.rar`, `.zst`, `.lz4` must be extracted first. **No DMG / VHD / VHDX / VDI / VMDK conversion.**
- **No UAS-only drives, USB hubs/docks or optical drives.** Only SCSI Bulk-Only Transport is implemented; multi-LUN readers use LUN 0.
- **No foreground service.** Writes and both direct-boot modes run while the app and its ViewModel are alive; leaving or killing the app can leave a drive incomplete or stop the HTTP server/leave a root gadget active. The screen is kept awake during an operation. A foreground service is a sensible next step for long writes and direct-boot sessions.
- **Requires a reasonably standard USB mass-storage implementation.** Cheap or unusual bridges may time out, ignore `SYNCHRONIZE CACHE`, or return unusual sense codes. Logs and sense translation are included to help diagnose them.
- **Physical USB validation so far covers the Ventoy path.** The release APK installs and launches on a Xiaomi Pad 5 (Android 13) and an HONOR PTP-N49 (Android 17); the protocol framing, command encoding, image classifier, flash/verify engine, Ventoy layout, exFAT builder and ISO-copy writer are covered by automated tests. On 2026-12-24 a PowerBoot 1.3.0 Ventoy USB (Kingston DataTraveler 3.0) booted on a Legacy/CSM PC into Ventoy and reached Windows Setup for the real Windows 10 and Windows 11 ISOs; full-file SHA-256 hashes of both files on the USB matched the phone originals and the official Microsoft hashes. Windows Setup restarted at roughly 70%; the USB was still connected and the PC booted Ventoy again, so a completed Windows installation is not yet verified. Single-image raw flashing and boot-from-USB validation also remain to be done.

## How it works

```
MainActivity
  └─ PowerBootApp (Compose, Material 3, dark blue theme)
       ├─ CreateScreen → four-mode chooser, drive/Single/Ventoy or direct-from-phone setup
       ├─ FlashProgressScreen / FlashResultScreen       (single image)
       ├─ VentoyProgressScreen / VentoyResultScreen     (Ventoy multi-ISO)
       ├─ PhoneUsbActiveScreen / NetworkBootActiveScreen (experimental direct boot)
       ├─ ActivityScreen / AboutScreen
       └─ MainViewModel  (StateFlow state machine, USB permission broadcasts)
            ├─ UsbDriveRepository ── UsbManager, UsbDeviceConnection
            │    └─ MassStorageBlockDevice ── BulkOnlyTransport ── CBW / data / CSW
            ├─ ImageRepository ── ContentResolver (SAF), SHA-256 stream
            ├─ FlashEngine (pure Kotlin) ── single-image raw write + verification
            ├─ VentoyInstaller + VentoyExFatPlanner + VentoyAssets + VentoyExFatFormatter
            ├─ PhoneUsbGadgetManager (root su + Android USB ConfigFS gadget)
            └─ NetworkBootServer + ContentBootFileSource + BootNetworkAddresses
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

### Direct-from-phone modes (experimental)

**Phone USB drive — root only.** The manager first runs a user-initiated `su` diagnostic: `id -u`, locates the existing gadget under `/config/usb_gadget` or `/sys/kernel/config/usb_gadget`, reads the UDC name and config directory, and probes that a `mass_storage` function directory can be created. It refuses to continue without root, a writable gadget, a UDC, a config and `CONFIG_USB_CONFIGFS_MASS_STORAGE`; FunctionFS is reported but not implemented as a backend.

When started, PowerBoot opens the selected document with a persistent file descriptor, asks root to resolve its local path (`readlink -f /proc/<pid>/fd/<fd>`), and builds a `mass_storage.pb0` function with `lun.0/cdrom` set for ISO or 0 for IMG, `ro=1`, `removable=1`, `lun.0/file` pointing at the document, and a symlink from Android's existing config (`configs/c.1`). It saves the original `sys.usb.config`, binds the UDC and keeps the descriptor open. Stopping unbinds the UDC, removes the symlink/function, and sets `sys.usb.config` to `none` and back to the saved value so Android's normal USB functions return. If setup fails, a cleanup path restores the gadget. The scripts are pure strings and are syntax-checked with `bash -n` in tests where bash is available; the actual gadget path can't run on the unrooted test tablet. Kernel options observed on the Mi Pad 5 (Android 13) include `CONFIG_USB_GADGET=y`, `CONFIG_USB_DWC3=y`, `CONFIG_USB_CONFIGFS=y`, `CONFIG_USB_CONFIGFS_MASS_STORAGE=y`, `CONFIG_USB_CONFIGFS_F_FS=y`, and UDC `a600000.dwc3`; there is no `su`, so the mode reports "Root access isn't available on this phone".

**Network boot — no root.** `NetworkBootServer` is a small pure-JVM HTTP/1.1 server bound to local port 8080 (falling back to a free port). It serves unmodified iPXE 2.0.0 `ipxe.efi` (x86-64, ARM64), Secure Boot shims (`shimx64.efi`, `shimaa64.efi`; iPXE loads the matching `ipxe.efi` from the same directory), generated `autoexec.ipxe`/`boot.ipxe` scripts and `/image` from `ContentBootFileSource`. `/image` supports `Range: bytes=start-end`, open-ended and suffix ranges, plus HEAD, so iPXE SAN boot can fetch chunks randomly; the server streams in 256 KiB chunks and never buffers the ISO. `autoexec.ipxe` runs `dhcp`, chains `boot.ipxe`, and `boot.ipxe` calls `sanboot http://<host>:<port>/image`. The server derives `<host>` from the request Host header, so URLs work for whichever of the phone's IPv4 addresses the PC used. It isn't a PXE/DHCP/TFTP server and does not support legacy BIOS.

The iPXE files are official v2.0.0 release binaries. `app/src/main/assets/ipxe/README.txt` lists hashes and provenance; the release archive SHA-256 is `01a526d4cc791fc30362259c609d6c506cc64a7bdff51b9a5eb788354e17eee1`. `THIRD_PARTY_NOTICES.md` records the GPL-2.0-or-later licence.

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
    NetworkBootServer.kt          local HTTP/iPXE server, Range-aware image streaming
    BootNetworkAddresses.kt       local IPv4 address discovery
    ScsiBotProtocol.kt            CBW / CSW framing
    ScsiCommands.kt               CDB builders + response parsers
    ImageClassifier.kt            safe image classification
  data/
    UsbDriveRepository.kt         discovery, permissions, interface matching
    MassStorageBlockDevice.kt     Bulk-Only Transport + SCSI block device
    ImageRepository.kt            SAF streams, positioned reads, SHA-256
    VentoyAssets.kt               pinned-hash loader for bundled Ventoy files
    ContentBootFileSource.kt      SAF document → seekable HTTP Range stream
    PhoneUsbGadgetManager.kt      root detection + Android USB mass-storage gadget scripts
  ui/
    MainViewModel.kt              state machine, broadcasts, single/Ventoy jobs
    UiModels.kt                   UI state, modes, setup validation
    components/CommonUi.kt        theme primitives and shared components
    screens/                      Create / Flash / Ventoy / DirectBoot / Activity / About
    theme/                        Color.kt, Theme.kt
app/src/main/assets/ventoy/       official Ventoy 1.1.19 files + provenance/readme
app/src/main/assets/ipxe/         official iPXE 2.0.0 UEFI + Secure Boot shims + hashes
app/src/test/java/...             JVM unit tests + Robolectric / Roborazzi UI tests
docs/VENTOY.md                    Ventoy layout, hashes and post-install steps
docs/DIRECT_BOOT.md               experimental Phone USB and Network boot details/limits
docs/DEVICE_TESTING.md            manual QA checklist
docs/screenshots/                 rendered preview captures + real Mi Pad 5 photo
dist/PowerBoot-1.3.0-debug.apk    installable debug build
dist/PowerBoot-1.3.0-release.apk  R8-minified build (debug-key signed for local use)
THIRD_PARTY_NOTICES.md            Ventoy / Ventoid / XZ / iPXE attribution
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
- `NetworkBootServerTest` — starts the real HTTP server on localhost and verifies iPXE asset routes, generated `autoexec.ipxe`/`boot.ipxe`, HTML escaping, 404/405 responses, full GET, HEAD, Range requests (closed/open/suffix/clamped), 416 handling and shutdown. This runs on the JVM, not against a booting PC.
- `PhoneUsbGadgetManagerTest` — parses root diagnostics, checks the generated detection/start/stop scripts for required ConfigFS mass-storage steps, read-only/CD-ROM flags, path quoting, cleanup and config restoration; runs `bash -n` on generated scripts when bash is available. It cannot execute the root gadget path in this environment.
- `FormattersTest` and `UiModelsTest` — size/time/speed formatting, single-image blockers, Ventoy ISO queue validation, direct-boot file/root/network prerequisite validation and active-operation busy states.
- `MainActivityTest` — launches the real exported Activity (theme, edge-to-edge setup and default ViewModel factory) under Robolectric and checks bottom navigation into About.
- `PowerBootScreenshotTest`, `CreateScreenScreenshotTest`, `ProgressScreenScreenshotTest`, `VentoyCreateScreenshotTest`, `VentoyProgressScreenshotTest`, `VentoyResultScreenshotTest`, `PhoneUsbCreateScreenshotTest`, `NetworkBootCreateScreenshotTest`, `PhoneUsbActiveScreenshotTest`, `NetworkBootActiveScreenshotTest` — real app-shell navigation plus deterministic renders of all setup/active/progress/result screens. `VentoyCreateInteractionTest` clicks the ISO remove/add controls and checks the multi-ISO confirmation, its ISO list and the acknowledgement requirement. The PNGs live in `docs/screenshots/`.

The 86 tests, `lintDebug`, and debug/release APK builds are run in this environment with JDK 17 and Android SDK 35. Robolectric runs on the JVM; it validates the Compose UI tree and rendering but does **not** replace testing against real USB hardware. See the device checklist.

## Build size

| Artifact | Size | Notes |
|---|---|---|
| [PowerBoot-1.3.0-release.apk](dist/PowerBoot-1.3.0-release.apk) | 17.5 MB (16.7 MiB) | R8-minified/shrunk; debug-key signed for local installation; includes Ventoy 1.1.19 and iPXE 2.0.0 assets |
| [PowerBoot-1.3.0-debug.apk](dist/PowerBoot-1.3.0-debug.apk) | 33.4 MB (31.9 MiB) | Debug signing and full Compose tooling |

The `.xz` Ventoy assets add roughly 14 MB and the six iPXE UEFI binaries add roughly 5 MB to both variants; Ventoy assets are decompressed and SHA-256 checked in memory only when Ventoy mode is used, and the iPXE files are served only in Network boot mode.

## Credits, licence and disclaimer

PowerBoot is **inspired by [Rufus](https://github.com/pbatard/rufus)**, the reliable USB formatting utility for Windows created by Pete Batard and contributors. The overall flow — drive, image, confirmation, write, verify, log — is deliberately familiar.

Ventoy mode uses **[Ventoy](https://github.com/ventoy/Ventoy) 1.1.19** by the Ventoy project and contributors (GPL-3.0). The bundled boot files are unmodified official release assets. PowerBoot is independent and is **not affiliated with or endorsed by** the Ventoy project.

The exFAT layout builder and install sequence were adapted from **[Ventoid](https://github.com/GPLaider/Ventoid)** (GPL-3.0-only), copyright Ventoid contributors. XZ decompression uses [XZ for Java](https://tukaani.org/xz/java.html) (public domain). See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for details.

Network boot serves unmodified **[iPXE](https://ipxe.org) 2.0.0** UEFI binaries and Secure Boot shims (GPL-2.0-or-later). PowerBoot is independent and not affiliated with or endorsed by the iPXE project.

PowerBoot is also **not affiliated with or endorsed by the Rufus project**, and contains no Rufus source code, icons or artwork. “Rufus” is used only to credit and describe the original project.

PowerBoot 1.3.0 — Copyright © 2026 PowerBoot contributors.

This program is free software: you can redistribute it and/or modify it under the terms of the **GNU General Public License** as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version. It is distributed **WITHOUT ANY WARRANTY**; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See [LICENSE](LICENSE) for the full text, also bundled in the app under “About → View GPL-3.0 licence & notices”.

Writing or installing a Ventoy layout replaces the partition table and data on the target drive. Use a drive whose contents you can lose.
