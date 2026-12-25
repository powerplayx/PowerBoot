# PowerBoot — device testing checklist

The JVM tests verify framing, command encoding, parsing, image classification and the complete write/verify state machine against an in-memory block device. They cannot verify Android's USB host stack, a specific OTG adapter or a specific drive's SCSI quirks. Use this checklist on real hardware before trusting a build.

> **Use a spare USB drive.** Every write test destroys the drive's existing contents. Never start with a disk that holds data you need. Keep the drive directly connected to the OTG adapter — no hub or dock.

## Completed so far

- **2026-12-24 — Xiaomi Pad 5 (`21051182G`), Android 13, release APK 1.0.0:** installed and launched successfully. The Create screen, dark theme, empty-drive state and bottom navigation rendered correctly.
- **2026-12-24 — Xiaomi Pad 5 (`21051182G`), Android 13, release APK 1.1.0:** installed as an update and launched successfully. The new Single image / Ventoy multi-ISO mode chooser rendered correctly, and a **Kingston DataTraveler 3.0 (28.9 GB, 512-byte sectors)** was detected and probed over USB OTG. The drive was **not written to**; the image flashing, Ventoy installation and boot-from-USB cases below still need to be run.
- **2026-12-24 — Xiaomi Pad 5 (`21051182G`), Android 13, release APK 1.2.0:** installed as an update and launched. **Ventoy mode + Add ISOs/Add more** queued two real files through Android's document picker (`ubuntu-26.04.1-desktop-amd64.iso`, 6.04 GB, and `Win11_25H2_English_x64_v2.iso`, 7.89 GB); the queue rendered both entries and the 13.9 GB total. A first read-only probe of the connected Kingston DataTraveler 3.0 timed out (`Sending the command block timed out or failed`); **Scan again** succeeded and showed 28.9 GB, 512-byte sectors. The preview then showed 28.8 GB exFAT Ventoy data, 32.0 MB VTOYEFI, ISO files 2 / 13.9 GB and 14.9 GB free after copying. **Install was not tapped and the drive was not written to**; the ISO-copy install and boot cases in section G still need to be run.
- **2026-12-24 — Xiaomi Pad 5 (`21051182G`), Android 13, release APK 1.2.1:** installed as an update and launched. The new **USB flash-drive brand mark** rendered in the in-app header and the USB-drive installer notification icon was used. A new USB drive appeared as `Ultra USB 3.0` and awaited USB permission; it was not accessed or written. The full ISO-copy install and boot cases remain untested on physical hardware.
- **2026-12-24 — Xiaomi Pad 5 (`21051182G`), Android 13, debug APK 1.3.0 (versionCode 5), unrooted:** installed and launched. The four-mode chooser rendered (screenshot `docs/screenshots/mi-pad-5.png`).
  - **Phone USB drive:** selected the mode and tapped **Check root & USB support**. It reported “Phone USB drive isn't available on this phone” / “Root access isn't available on this phone — PowerBoot couldn't run 'su'…” with no crash or USB state change (`docs/screenshots/mi-pad-5-phone-usb.png`). This verifies the unrooted rejection path only; the actual root gadget start/stop path remains untested.
  - **Network boot:** selected the real `ubuntu-26.04.1-desktop-amd64.iso` via the picker, saw `192.168.1.114`, and started the server on port 8080. From a PC on the same Wi-Fi: `/` returned the status page; `/x86_64/autoexec.ipxe` chained to `http://192.168.1.114:8080/boot.ipxe`; `/boot.ipxe` contained `sanboot http://192.168.1.114:8080/image`; `/x86_64/ipxe.efi` matched the pinned SHA-256 `868aa3…0034`. `HEAD /image` returned `Content-Length: 6482409472`; `Range: bytes=1048576-1049600` returned 206, 1025 bytes, `Content-Range: bytes 1048576-1049600/6482409472`; `Range: bytes=-512` returned 206, 512 bytes. Android Back stopped the server (logcat `PowerBoot: Network boot server stopped.`) and the port then timed out. **No PC was booted through iPXE and no data was written.** This covers the LAN HTTP server and Range behaviour; firmware/iPXE SAN boot compatibility remains to be tested.
- **2026-12-24 — HONOR PTP-N49 (`HNPTPX`), Android 17 (SDK 37), build `PTP-N49 11.0.0.140(C901E3)`, kernel `6.6.118-android15`, 1280×2800 @ 560 dpi, release APK 1.3.0:** verified the installed base APK SHA-256 equals the published `PowerBoot-1.3.0-release.apk` (`8a58c3a71bea94fe5f21cfc051e887c73c4fc05c77c78b0fde9a658ce6c253da`). Launched and rendered the four-mode Create screen correctly (`docs/screenshots/honor-ptp-n49.png`); no crash or ANR in logcat. `ro.build.type=user`, `ro.debuggable=0`, bootloader locked, no `su` found.
  - **Phone USB drive (section H):** root preflight correctly reported "Phone USB drive isn't available on this phone — Root access isn't available on this phone — PowerBoot couldn't run 'su'…" (`docs/screenshots/honor-ptp-n49-phone-usb.png`). Honor's `/proc/config.gz` has `CONFIG_USB_GADGET=y`, `CONFIG_USB_CONFIGFS=y`, `CONFIG_USB_CONFIGFS_MASS_STORAGE=y`, `CONFIG_USB_F_MASS_STORAGE=y`, `CONFIG_USB_CONFIGFS_F_FS=y` (legacy `CONFIG_USB_FUNCTIONFS` not set); `getprop sys.usb.config` and `sys.usb.state` both returned `hisuite,mtp,mass_storage`. `/sys/class/udc` was not listable as shell. Rooted start/stop path not tested.
  - **Network boot (section I HTTP subset):** picked the real `archlinux-2026.01.01-x86_64.iso` (1,538,670,592 bytes) from `Download/iso` through Honor's DocumentsUI; address shown `192.168.1.120`; server started on port 8080 (`docs/screenshots/honor-ptp-n49-network.png`). From a PC on the same Wi-Fi, verified `/` status page, generated `/x86_64/autoexec.ipxe` and `/boot.ipxe`, SHA-256 matches for served `x86_64/ipxe.efi`, `x86_64-sb/shimx64.efi` and `arm64-sb/shimaa64.efi`, `HEAD /image` → `Content-Length: 1538670592`, and `Range: bytes=1048576-1050623` → 206, 2,048 bytes, `Content-Range: bytes 1048576-1050623/1538670592`. The HTTP 2,048 bytes matched an independent `dd` read of the same file range on the Honor exactly (SHA-256 `781e8dce25552bdcdae6130cbb0b97e48350389dcf3522b0ef6e11ff26fd08b3`). Back stopped the server and the port timed out. No PC booted through iPXE; no USB drive was written. `INTERNET` permission was granted and the local HTTP server worked.

- **2026-12-24 — HONOR PTP-N49, real Ventoy write and boot (user-run, then verified over ADB):** after the OTG connection was re-seated and the Kingston DataTraveler 3.0 enumerated as class 8 / subclass 6 / protocol `0x50` (name `DataTraveler 3.0`, serial `E0D55EA573E71750D9320C97`), the user created a Ventoy drive with PowerBoot 1.3.0. After the screen was unlocked, Android mounted the Ventoy data volume as `public:8:97 mounted 1234-5678` at `/storage/1234-5678`. It contained `Win10_22H2_English_x64v1.iso`, `Win11_25H2_English_x64_v2.iso` and `cachyos-desktop-linux-261123.iso`.
  - **Full-file checksum comparison (not just the app's 512-byte sample):**

    | File | Original on Honor `/sdcard/Download/os setup/` | Copy on Ventoy USB `/storage/1234-5678/` | Official Microsoft SHA-256 |
    |---|---|---|---|
    | `Win10_22H2_English_x64v1.iso` | `a6f470ca6d331eb353b815c043e327a347f594f37ff525f17764738fe812852e` | same | same ✅ |
    | `Win11_25H2_English_x64_v2.iso` | `768984706b909479417b2368438909440f2967ff05c6a9195ed2667254e465e3` | same | same ✅ |

    Both originals and both copies are bit-for-bit identical to the official images. Original checksums were computed with `/system/bin/sha256sum` over ADB; USB copies were hashed after mounting on the Honor.
  - **Boot test on a Legacy/CSM PC:** the USB booted to Ventoy and both Windows ISOs reached Windows Setup. Setup then **restarted at roughly 70% with the USB still connected**, and the PC booted Ventoy again. Because this happened with both Win10 and Win11, and the copied ISOs hash-match, this is consistent with Windows Setup's normal first reboot re-entering the USB rather than a corrupt ISO/copy. **A completed Windows installation and first desktop boot have not been verified yet.** Next attempt: unplug the USB at the first restart (or put the internal SSD/HDD/Windows Boot Manager first in boot order); for Win10 in Legacy/CSM use an MBR target disk; Win11 requires UEFI.

## Test bench

- Android phone with USB OTG support, Android 8.0+ (test both an older and a newer release if possible).
- OTG adapter (USB-C or micro-USB to USB-A).
- At least two drives from different vendors: one small USB 2.0 flash drive and one USB 3.x flash drive or SSD enclosure that reports Bulk-Only Transport (not UAS-only).
- A FAT32/exFAT-formatted USB drive with harmless files on it, so you can see capacity and old signatures being replaced.
- A second phone/PC to boot from the result, or a VM with USB passthrough.
- `adb` and a log reader (`adb logcat -s PowerBoot`).

## Test images

| Image | Expected |
|---|---|
| Ubuntu Desktop or Fedora Workstation hybrid ISO | Detected as `HYBRID_ISO`, **RAW-WRITABLE**. |
| Raspberry Pi OS or Armbian `.img` (uncompressed) | Detected as `RAW_IMAGE`, **RAW-WRITABLE**. |
| Pure optical ISO without a hybrid MBR (for example, a plain `genisoimage`-built ISO) | Detected as `PURE_ISO`, **BLOCKED** with hybrid-ISO guidance. |
| Official Windows 11/10 ISO | Detected as `WINDOWS_ISO`, **BLOCKED**; no write is allowed. |
| `ubuntu.iso.xz` or a `.zip` | Detected as `COMPRESSED`, **BLOCKED**. |
| A text file renamed to `.img` | `RAW_IMAGE` with a “no boot signature” warning (raw files are allowed; only use them when intentional). |
| A text file renamed to `.iso` | `UNKNOWN`, **BLOCKED** with ISO 9660 guidance. |

To produce a small pure optical ISO for testing (contents don't matter for the classifier):

```bash
mkdir iso-test && echo hello > iso-test/hello.txt
genisoimage -o pure.iso iso-test      # Linux; no -isohybrid-mbr
```

For an end-to-end Linux live image use the distribution's official hybrid ISO. Test at least one image larger than 1 GiB to exercise sustained streaming.

## Test cases

### A. Startup and discovery

- [ ] Fresh install opens on **Create** with the dark navy / electric-blue theme and no crash.
- [ ] With no drive attached, the Target drive card explains how to connect a drive; the Flash button is disabled with the “Plug in…” hint.
- [ ] Plugging in a supported drive logs “USB device attached” and lists it within a few seconds. If not, **Scan again** lists it.
- [ ] An unsupported USB device (UAS-only SSD, hub, mouse) is not listed as a usable drive.
- [ ] With one drive, tapping its row raises Android's USB permission dialog. Deny → a denial message appears and the row still asks for access. Tap again and allow → capacity / sector size appear and the row is selected.
- [ ] With two supported drives, both are listed; each can be selected by tapping. Capabilities appear per row.
- [ ] Detaching a drive removes it from the list and shows a disconnect message; nothing crashes.

### B. Image picker and classification

- [ ] Tapping **Choose an ISO or IMG** opens Android's document picker and does not request broad storage permission.
- [ ] Selecting each test image produces the expected badge, headline, reasons and detail rows from the table above.
- [ ] The Flash button stays disabled with a useful hint for every blocked or oversized image.
- [ ] Changing the image cancels an in-progress checksum and the old image never overwrites the new one.
- [ ] **SHA-256** finishes with the same digest as `sha256sum <image>` on a PC. On a slow provider the percentage advances smoothly.
- [ ] Rotating the phone on the setup screen keeps drive/image/settings.

### C. Confirmation and start

- [ ] Flash is disabled until a ready drive and a raw-writable image that fits are both present.
- [ ] For an image larger than the drive, the hint says the image is larger than the selected drive and no dialog opens.
- [ ] Tapping **Flash drive** opens “ERASE THIS DRIVE?” with the target, image, options and a permanent-erasure warning.
- [ ] **Erase & flash** stays disabled until the acknowledgement box is ticked; Cancel and tapping outside both dismiss without writing.
- [ ] After confirming, the bottom bar disappears, the status bar/navigation bar remain legible, and the progress screen appears.

### D. Flashing

- [ ] The progress ring advances through Preparing → Writing → Clearing tail (if enabled) → Verifying (if enabled) → Finalizing. The percentage never goes backwards.
- [ ] Speed, elapsed and remaining values update; the screen stays on (no lock screen timeout).
- [ ] Average throughput is reasonable for the drive (for example, roughly 3–10 MB/s for USB 2.0 and tens of MB/s for USB 3.x, depending on the phone port and adapter).
- [ ] The drive's activity LED/behaviour is consistent with a sustained write; the phone does not overheat or lose the connection during a >1 GiB image.
- [ ] **Stop flashing** opens the “Stop flashing?” dialog. **Keep flashing** resumes. **Stop anyway** leads to the “Flashing stopped” result, not a crash. The drive is released; reflashing it works.
- [ ] Unplugging the drive during a write leads to a clear failure result (not an infinite spinner); reconnecting and scanning works for the next attempt.
- [ ] Pressing Back during a flash asks to stop rather than silently leaving the screen.

### E. Success result and verification on a PC

- [ ] On success, the result reads **Boot drive ready.** and the summary shows image, drive, duration, average speed and SHA-256.
- [ ] With verification on, the label says **READBACK VERIFIED**; with it off it clearly says the image was not read back.
- [ ] If a checksum was computed before flashing, the result says the readback matches.
- [ ] On a PC, the first `image-size` bytes of the drive match the original image exactly:

  ```bash
  # Linux example; replace /dev/sdX with the whole USB drive (not a partition).
  sudo head -c "$(stat -c%s image.iso)" /dev/sdX | sha256sum
  sha256sum image.iso
  ```

  The digests must match.
- [ ] With **Clear tail boot signatures** enabled and an image smaller than the drive, the final ~1 MiB of the drive is zeroed when read raw. With the option disabled, the old trailing bytes remain.
- [ ] Boot the target PC from the drive in UEFI mode. Where supported by the image, also try BIOS/legacy mode. This is the real proof that the result is bootable.
- [ ] After unplug/replug or reboot, Android can mount the newly written drive (or shows its expected unformatted prompt for a Linux filesystem).

### F. Failure and log paths

- [ ] Use a deliberately bad drive / interrupted connection and confirm the failure screen shows a clear message and the log contains the underlying SCSI sense or I/O error.
- [ ] A write-protected SD card via a USB reader produces a write-protected result (SCSI sense key 0x7) or a clear error, never a false success.
- [ ] **View activity log** opens the newest-first list. **Save log** uses the system save dialog and writes a readable `.txt` with timestamps, device info and the full SHA-256.
- [ ] **Clear** empties the list after confirmation-free tap; **Save log** then disables.
- [ ] **Flash another** returns to setup with the image cleared and the drive re-probed if still connected. **Back to setup** from a failure keeps the selected image for a retry.
- [ ] **About** → GPL dialogs scroll; the licence text loads from bundled assets; links open in a browser (not required for flashing).

### G. Ventoy multi-ISO mode

- [ ] In **Create**, select **Ventoy multi-ISO** under “CHOOSE A METHOD”. The single-image Boot image / Flash options sections disappear, the drive stays selected, and the Ventoy setup card with **ISO FILES TO COPY** appears.
- [ ] Tap **Add ISOs**. The multi-document picker accepts `.iso` files from local storage and Downloads. Select two ISOs (for example an Ubuntu hybrid ISO and an official Windows ISO > 4 GiB). The queue shows both names, sizes and the total. **Add more** adds another file; the **×** button removes the right item. Selecting the same document again does not duplicate it.
- [ ] Select a non-ISO file (for example a `.zip`) and an empty file: they are skipped, the activity log explains why, and the queue does not change. If nothing new was accepted a snackbar says so.
- [ ] With no ISOs selected, the queue card explains that Ventoy would be empty. **Add ISOs** appears; the action is **Install Ventoy**. With files queued the action becomes **Install Ventoy & copy N ISOs** and the explanatory notice says the ISOs are copied for you.
- [ ] With a 64 GB drive on MBR, the preview reads about **64.0 GB** Ventoy data (exFAT) plus **32.0 MB** VTOYEFI, shows the ISO count/bytes and a free-after-copy value. Selecting GPT updates the layout; MBR shows the DEFAULT pill.
- [ ] Queue files whose total exceeds the free exFAT space (on a small test drive, e.g. a 64 MB drive with one 40 MB ISO): the preview shows “Selected ISO files don't fit”, the blocker names the available bytes, and **Install Ventoy & copy…** is disabled. Removing the file clears the blocker.
- [ ] A drive reporting 4096-byte sectors shows “Ventoy mode needs a 512-byte-sector drive…” and a disabled action. A drive under 64 MB shows a too-small hint. A drive over 2 TB with MBR selected says to use GPT; selecting GPT clears the blocker.
- [ ] **Install Ventoy & copy N ISOs** opens the “ERASE & INSTALL VENTOY?” dialog. It includes target, layout, boot files, ISO count/total and the selected names. The description says the ISOs will be copied. **Erase & install** stays disabled until acknowledged; Cancel/outside tap dismisses without writing.
- [ ] The progress screen goes through Preparing Ventoy files → Writing partition table → Installing Ventoy bootloader → Formatting exFAT data partition → Writing VTOYEFI boot files → **Copying ISO files** → Verifying written sectors. During the copy stage it shows the current ISO name, its file index/count and a byte total. The percentage never decreases; the screen stays on.
- [ ] **Stop install** asks “Stop Ventoy install?”. **Keep installing** resumes. **Stop anyway** during the ISO copy ends at the “Ventoy install stopped” result; the drive is treated as incomplete and reinstalling works.
- [ ] On success with queued ISOs the result says **Multi-ISO drive ready.**, lists the copied files and sizes, and instructs you to unplug the drive and boot the PC. With no ISOs selected the title is “Ventoy drive ready.” and the steps explain copying ISOs later.
- [ ] Reconnect the drive to a PC. `lsblk -f` (Linux) should show partition 1 exFAT labelled **Ventoy** and partition 2 a 32 MB partition (often hidden); `sudo fdisk -l /dev/sdX` shows the two partitions and the expected MBR/GPT layout. Mount partition 1 and confirm the copied files exist and their sizes match. Compare content, e.g. `sha256sum` of the mounted ISO and the original (multi-GB files can take a while). Do not rely on Android showing the second partition — the app should not require that.
- [ ] Boot the target PC in UEFI mode: the Ventoy menu appears and at least two ISOs copied by PowerBoot boot. The > 4 GiB Windows ISO checks exFAT large-file support. On a Secure Boot PC, perform the one-time MOK enrollment if prompted.
- [ ] Repeat at least one Ventoy copy with **GPT** and boot it in both UEFI (and, if available, BIOS/CSM) modes. Check that a raw read of LBA 0 shows partition type `0x07`/`0xEF` for MBR or `0xEE` for GPT, and that no old files remain.
- [ ] Test unusual names: select an ISO with spaces and a long filename, and two files differing only by case. The result/queue keeps the original names; on the mounted Ventoy partition the sanitized/unique exFAT names exist and still boot. (Invalid characters become `_`, duplicates get ` (2)`, names are capped at 255 UTF-16 units.)
- [ ] Failure paths: disconnect the drive during **Copying ISO files** (clear failure, no false success); modify/truncate a queued file during copy if practical (install fails with “ended early”); stop during the copy; then reinstall and confirm success.
- [ ] After the install, use **Activity → Save log** and keep it with the test record. The log should include the queued ISO count/bytes, each “copying <file> (n/N)” line, and the final list of copied ISOs.

### H. Phone USB drive (root only, experimental)

- [ ] On an **unrooted** phone, select **Phone USB drive**, tap **Check root & USB support** and confirm it reports “Root access isn't available on this phone” without crashing or changing USB state. (This was checked on the Mi Pad 5; see Completed so far.)
- [ ] On a rooted test device, read the root-manager prompt and confirm the diagnostic reports the UDC, ConfigFS gadget path, `mass_storage` and FunctionFS results. A device without `/config/usb_gadget` or without ConfigFS mass storage must be refused with a clear reason.
- [ ] Choose a small bootable IMG or ISO. Confirm the row shows the name/size/type. With an ISO, confirm the hint says “read-only USB CD-ROM”; with an IMG it says “read-only USB disk”. The Start button must stay disabled until the support check passes.
- [ ] Tap **Start phone USB drive**. The active screen should show the file, type, gadget path and UDC. Connect the phone to a PC with a USB data cable and check whether the PC sees a USB CD-ROM/disk. (MTP/ADB may disconnect.)
- [ ] Boot the PC from the virtual CD-ROM or disk. A raw/hybrid IMG needs a bootable partition table; an ISO needs firmware support for USB CD-ROM boot. Try at least one Linux hybrid ISO and one Windows ISO if available.
- [ ] Tap **Stop phone USB drive**. Confirm the virtual device disappears and normal Android USB/MTP works again (or a reboot restores it). Check that the selected file on the phone is unchanged (read-only).
- [ ] Failure paths: deny root; select a SAF provider that doesn't expose a local path; disconnect during start; force-stop the app while active. Each must either clean up or leave a documented recovery path; reboot must always restore normal USB.
- [ ] Save the activity log. Record the phone/ROM/root manager, kernel version and `/proc/config.gz` USB gadget options.

### I. Network boot (no root, experimental, UEFI only)

- [ ] On an unrooted phone, select **Network boot**. Confirm the mode card/description and the warning that this is experimental, UEFI-only and image-dependent. No root prompt should appear.
- [ ] Tap **Choose ISO or IMG** and select a `.iso` or `.img`. Non-ISO/IMG files must be rejected with a message; the chosen file must show with its name/size/type. **Refresh** should update the phone's Wi-Fi/hotspot IPv4 address (no `rmnet`/cellular/loopback addresses).
- [ ] On a PC reachable from the phone, start the server and verify the HTTP endpoint with a browser or curl **without booting**:
  - `GET /` returns the status page and lists the four boot URLs for the requesting host.
  - `GET /x86_64/ipxe.efi` (and the other five asset paths) returns the correct byte count. Compare SHA-256 with `assets/ipxe/README.txt`.
  - `GET /x86_64/autoexec.ipxe` contains `dhcp || goto failed` and `chain http://<host>:<port>/boot.ipxe || goto failed`; `/boot.ipxe` contains `sanboot http://<host>:<port>/image || goto failed`.
  - `GET /image` returns the file with `Accept-Ranges: bytes`. `Range: bytes=100-199` returns `206` with `Content-Range: bytes 100-199/<size>` and the correct 100 bytes; `HEAD /image` has the correct `Content-Length` and no body; an out-of-range request returns `416`.
  - Stopping the server makes the URL unreachable. The app must have `INTERNET` permission in its manifest for this local server.
- [ ] On a UEFI PC (prefer a spare/test PC) connected to the same Wi-Fi/hotspot, open the firmware **HTTP Boot / Network Boot** menu. Enter the x86-64 (or ARM64) URL for the image, first trying the Secure Boot OFF URL on a PC with Secure Boot disabled. Confirm iPXE is fetched, autoexec runs, and `/boot.ipxe` starts.
- [ ] The PC attempts to SAN-boot the selected image. Record whether it succeeds; try a UEFI-bootable raw IMG, a hybrid Linux ISO and (if available) an optical-only Windows ISO to document which layouts work. A failure at SAN boot is expected for unsupported images; record the iPXE message.
- [ ] Secure Boot ON: try the signed shim URLs (`/x86_64-sb/shimx64.efi`, `/arm64-sb/shimaa64.efi`). Confirm iPXE loads or record the firmware error; then test whether the selected image's own bootloader passes Secure Boot.
- [ ] Keep the app open on the active screen, then leave/stop it: the server must stop and the notification-free UI must return to setup. Kill the app while active and confirm the server stops when the process dies.
- [ ] Check the activity log for the server port, phone addresses and selected file. Only use a trusted network; note that `INTERNET` permission exists solely for this local HTTP listener.

## What to attach to a bug report

1. Phone model, Android version and build number.
2. Drive make/model/capacity and whether it is a flash drive, card reader or SSD enclosure.
3. OTG adapter or cable type.
4. Image name, size and expected classification (you don't need to share the image itself).
5. The saved activity log from the app and, if possible, `adb logcat -d -s PowerBoot`.
6. Whether the drive still enumerates on a PC and what a raw read of its first 512 bytes shows.

## Known hardware caveats

- **UAS-only SSDs** — the drive exposes interface class 8, subclass 6, protocol `0x62` instead of `0x50`. PowerBoot doesn't support these; use a different enclosure or a USB 2.0 flash drive for now.
- **Hubs / docks** — composite devices with extra interfaces or power problems often fail to claim. Connect directly.
- **Optical drives** — recognised and rejected with a message; they are not write targets.
- **Multi-slot card readers** — only LUN 0 is used.
- **`SYNCHRONIZE CACHE` not implemented** — a few bridges reply `ILLEGAL REQUEST` to this optional command. PowerBoot ignores that specific reply after the writes have completed; other sync errors are surfaced.
- **Phones with aggressive background limits** — keep the app in the foreground. A foreground service for background flashing is a planned enhancement, not part of 1.1.0.
