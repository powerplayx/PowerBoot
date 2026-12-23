# PowerBoot — device testing checklist

The JVM tests verify framing, command encoding, parsing, image classification and the complete write/verify state machine against an in-memory block device. They cannot verify Android's USB host stack, a specific OTG adapter or a specific drive's SCSI quirks. Use this checklist on real hardware before trusting a build.

> **Use a spare USB drive.** Every write test destroys the drive's existing contents. Never start with a disk that holds data you need. Keep the drive directly connected to the OTG adapter — no hub or dock.

## Completed so far

- **2026-12-24 — Xiaomi Pad 5 (`21051182G`), Android 13, release APK 1.0.0:** installed and launched successfully. The Create screen, dark theme, empty-drive state and bottom navigation rendered correctly (see `docs/screenshots/mi-pad-5.png`). No USB OTG drive was attached for this check, so all drive-access and flashing cases below remain to be run.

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
- **Phones with aggressive background limits** — keep the app in the foreground. A foreground service for background flashing is a planned enhancement, not part of 1.0.0.
