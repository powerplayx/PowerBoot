# Direct-from-phone boot modes (experimental)

PowerBoot 1.3.0 adds two choices beside **Single image** and **Ventoy multi-ISO**. Both are experimental and both boot from one selected `.iso` or `.img` file on the phone; neither copies or modifies the selected file.

## Phone USB drive — root only

### What it does

The phone's USB port normally acts as a device (MTP/PTP/ADB/tethering) when connected to a PC. Android has no public API for an ordinary app to expose a file as USB mass storage. This mode instead uses root to attach a ConfigFS mass-storage function to Android's existing USB gadget, so the PC sees a virtual USB CD-ROM (for an ISO) or a USB disk (for an IMG).

PowerBoot never roots the phone and never asks for anything except a root shell command when you tap **Check root & USB support** or start/stop the mode. Root managers (Magisk, KernelSU, etc.) may show their own prompt.

### Requirements and preflight

- Root through the device's `su` implementation.
- An existing Android USB gadget at `/config/usb_gadget/*` or `/sys/kernel/config/usb_gadget/*`, with a config directory and a UDC under `/sys/class/udc`.
- Kernel `CONFIG_USB_CONFIGFS_MASS_STORAGE=y` and permission to create functions. FunctionFS presence is reported but no FunctionFS backend is implemented.
- A USB data cable from the phone to the PC. Do not use an OTG adapter in this mode.

The **Check root & USB support** button runs a diagnostic script and then refuses cleanly unless every check passes. It doesn't modify the gadget during the check beyond transiently creating and removing a probe function directory under `functions/`.

### What the root scripts do

Start:

1. Open the selected SAF document in the app and keep its descriptor alive. With root, resolve the local path using `readlink -f /proc/<app-pid>/fd/<fd>`.
2. Create `functions/mass_storage.pb0` and a LUN `lun.0`. Set `cdrom=1` for an ISO (0 for IMG), `ro=1`, `removable=1`, and point `lun.0/file` at the resolved path.
3. Save the original `sys.usb.config` property, unbind the UDC, symlink `mass_storage.pb0` into the first existing config directory (usually `configs/c.1`), and bind the UDC again.
4. On any failure, cleanup unbinds the UDC, removes the symlink and function, clears the LUN file, removes the state files and sets `sys.usb.config` back to the saved value.

Stop:

1. Unbind the UDC.
2. Remove the config symlink, clear `lun.0/file`, remove the function directory and delete the state files.
3. Set `sys.usb.config` to `none`, then back to the saved value so Android's USB service can restore normal USB functions.

If the app process is killed while active, the gadget may stay attached until you reboot. Rebooting always restores the normal USB configuration; Android's init rewrites its own gadget on boot.

### Device support observed

On the project's Xiaomi Pad 5 (`21051182G`, Android 13, user build, locked bootloader):

- No `su` binary is available; the mode correctly reports **Root access is unavailable on this phone**.
- Kernel command line reports `4.14.180-perf-g98d7380da`.
- `/proc/config.gz` shows:
  - `CONFIG_USB_GADGET=y`, `CONFIG_USB_DWC3=y`, `CONFIG_USB_DWC3_DUAL_ROLE=y`
  - `CONFIG_USB_CONFIGFS=y`, `CONFIG_USB_CONFIGFS_MASS_STORAGE=y`, `CONFIG_USB_CONFIGFS_F_FS=y`
  - `CONFIG_USB_CONFIGFS_NCM=y`, `CONFIG_USB_CONFIGFS_RNDIS=y` (tethering)
- UDC: `a600000.dwc3`.

So the kernel advertises the needed functions, but the device is not rooted; `ro.debuggable=0`, `ro.secure=1`, `ro.boot.veritymode=enforcing`, `ro.boot.flash.locked=1`. The actual root gadget path has **not** been run on hardware in this project. The scripts are checked with `bash -n` in unit tests where bash is available, and detection/quoting logic has unit tests.

### Limits and safety

- Read-only: the PC cannot write to the selected file.
- An ISO is exposed as USB CD-ROM; a PC must support booting from USB CD-ROM. An IMG is exposed as USB disk; it needs a bootable partition table / hybrid layout.
- Vendor init/USB HAL may reclaim the USB gadget on some ROMs, and SELinux policies differ. The mode reports errors and attempts cleanup, but this is not guaranteed on every rooted ROM.
- Android's MTP/ADB may disconnect while the mode is active. This is expected because the gadget configuration changes.
- No partition table or files are written to the phone storage by this mode.

## Network boot — no root (UEFI HTTP Boot + iPXE)

### What it does

PowerBoot runs a small HTTP server on the phone. A UEFI PC is pointed at one of the URLs shown in the app. The PC's firmware downloads iPXE (or its shim) from the phone, iPXE automatically fetches `autoexec.ipxe` from the same directory, chains the generated `boot.ipxe`, and calls `sanboot` on the selected file served at `/image`.

### Requirements

- UEFI PC with **HTTP Boot** or **Network Boot** in the firmware boot menu that lets you enter a URL (or a DHCP/router setup that points at it).
- Phone and PC on the same Wi-Fi network, or the PC connected to the phone's Wi-Fi hotspot.
- Keep PowerBoot open and the phone awake during boot.
- No root, no USB cable. `INTERNET` permission is used solely to bind the local listening socket. No outbound requests are made.

### URLs and assets

After Start, the active screen shows addresses like `http://192.168.1.114:8080/...` (port 8080 if available, otherwise a free high port). Four boot entry points are offered:

| PC | Secure Boot | URL path (after `http://<phone>:<port>`) |
|---|---|---|
| x86-64 UEFI | ON (signed shim) | `/x86_64-sb/shimx64.efi` — shim loads `/x86_64-sb/ipxe.efi` |
| x86-64 UEFI | OFF | `/x86_64/ipxe.efi` |
| ARM64 UEFI | ON (signed shim) | `/arm64-sb/shimaa64.efi` — shim loads `/arm64-sb/ipxe.efi` |
| ARM64 UEFI | OFF | `/arm64/ipxe.efi` |

`/x86_64/autoexec.ipxe`, `/x86_64-sb/autoexec.ipxe`, `/arm64/autoexec.ipxe` and `/arm64-sb/autoexec.ipxe` are generated to:

```ipxe
#!ipxe
echo PowerBoot network boot
dhcp || goto failed
chain http://<host>:<port>/boot.ipxe || goto failed
:failed
...
```

`/boot.ipxe` calls:

```ipxe
#!ipxe
echo PowerBoot network boot
sanboot http://<host>:<port>/image || goto failed
:failed
...
```

`/image` serves the selected file with HTTP Range support (`bytes=start-end`, open-ended and suffix ranges, 206 responses, 416 for invalid ranges, HEAD, and `Connection: close`). The server streams from a fresh seekable descriptor per request (with a skip fallback for non-seekable providers) and never holds the whole file in memory. It listens only while the active screen is open; leaving the screen/stopping closes the server, sockets and executor.

The iPXE files come from the official v2.0.0 `ipxeboot.tar.gz` release (SHA-256 `01a526d4cc791fc30362259c609d6c506cc64a7bdff51b9a5eb788354e17eee1`). Six unmodified files are bundled under `app/src/main/assets/ipxe/`; their individual hashes and provenance are in that directory's `README.txt`. iPXE is GPL-2.0-or-later; see `THIRD_PARTY_NOTICES.md`.

### Critical limits

- **UEFI only; no legacy BIOS PXE, DHCP, proxyDHCP or TFTP server.** The PC's firmware must already have a network connection and let you enter a boot URL (or your own DHCP server point at the phone).
- **Only UEFI-bootable image layouts have a chance.** `sanboot` presents the HTTP object as a SAN disk. IMG files with a bootable GPT/MBR + EFI partition generally fit best. Hybrid ISOs that contain a UEFI-bootable partition may work. Optical-only ISOs (El Torito without a bootable disk partition) and many Windows ISOs will typically fail to boot through SAN. This mode does not extract ISOs, run `wimboot`, or emulate iVentoy's virtual media layer.
- **Secure Boot is a two-layer problem.** The signed shim + signed iPXE can satisfy firmware for iPXE itself, but once iPXE hands control to the ISO/IMG's bootloader, the image's bootloader must also be accepted by Secure Boot. Disable Secure Boot on the PC for unsigned images.
- The server is reachable by anything on the same network while running. Use a trusted network and stop it when done.
- Not verified end-to-end booting a physical PC in this project. The server, Range behaviour, generated scripts and assets are covered by unit tests; the app's local server/endpoint is exercised on the tablet over the LAN in device testing. Boot success remains firmware- and image-dependent.

### Troubleshooting

- No boot URL menu or no HTTP Boot option: this PC/firmware can't use this mode. Use a USB drive or Phone USB drive instead.
- iPXE loads but can't reach `/boot.ipxe`: ensure the PC and phone are on the same network/hotspot, the app is still on the active screen, and use the IP address shown for that network. Refresh the address after switching Wi-Fi.
- iPXE shows its shell or returns "could not boot this image": the selected ISO/IMG isn't a UEFI-bootable SAN target. Try a raw IMG or hybrid ISO with a UEFI partition; optical-only installers won't work here.
- Secure Boot violation: try the Secure Boot OFF URL after disabling Secure Boot in the PC firmware, or use an image with a signed bootloader.
- The phone address isn't listed: turn on Wi-Fi or the hotspot and tap Refresh. The app ignores cellular `rmnet` interfaces, loopback and link-local addresses.

