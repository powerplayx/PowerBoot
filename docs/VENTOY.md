# Ventoy mode

PowerBoot can prepare a USB drive in two ways:

1. **Single image** — write one raw disk image or hybrid ISO directly to the drive (the original PowerBoot flow).
2. **Ventoy multi-ISO** — install Ventoy 1.1.19's boot chain and create an exFAT **Ventoy** data partition plus a 32 MB **VTOYEFI** partition. Choose one or more `.iso` files in the app before starting: after VTOYEFI is written, PowerBoot copies them straight into the Ventoy partition. You can then boot the drive and pick one from Ventoy's menu without Android ever mounting the second partition.

## What Ventoy mode writes

The layout follows upstream `INSTALL/tool/ventoy_lib.sh` for 512-byte-sector drives:

| Region | MBR layout | GPT layout |
|---|---|---|
| Partition table | LBA 0, two primary entries | Protective MBR + primary GPT (LBA 1–33) + backup GPT at end of disk |
| GRUB `boot.img` code | LBA 0, first 446 bytes | LBA 0, first 446 bytes, kernel sector patched to LBA 34 |
| GRUB `core.img` | 2,047 sectors from LBA 1 | 2,014 sectors from LBA 34; block-list patched to LBA 35 |
| Ventoy data partition | Partition 1: type `0x07`, starts at LBA 2048 | Partition 1: Microsoft Basic Data, starts at LBA 2048 |
| VTOYEFI partition | Partition 2: type `0xEF`, 65,536 sectors (32 MiB) | Partition 2: Microsoft Basic Data, 32 MiB, no-automount attribute |
| Data filesystem | exFAT, label `Ventoy` | exFAT, label `Ventoy` |
| EFI filesystem | `ventoy.disk.img`, label/system files from upstream | same |

The data partition ends immediately before the 32 MiB VTOYEFI partition; its start is 4 KiB-aligned. GPT reserves the last 34 sectors for the backup partition table. Drives with native 4 KiB sectors are rejected, matching the upstream installer's 512-byte-sector requirement. MBR is rejected above 2 TiB; use GPT there.

The exFAT formatter builds the main/backup boot regions with valid checksums, the FAT, allocation bitmap, upcase table and root directory (including the `Ventoy` volume label), following the approach used by Ventoid. The EFI image is the unmodified upstream 32 MiB `ventoy.disk.img`; it includes Ventoy's Secure Boot chain.

## ISO queue and direct exFAT copying

This is how PowerBoot avoids relying on Android to mount the second partition:

1. In the Ventoy setup card, **Add ISOs** opens Android's multi-document picker. Only `.iso` files with a known, non-zero size are queued. The queue shows each file and size and lets you remove items before starting.
2. `VentoyExFatPlanner` checks the selected files against the free exFAT space. It sanitizes names for exFAT (invalid characters become `_`, trailing dots/spaces are removed, duplicates get ` (2)` etc., and long names are truncated to 255 UTF-16 units while keeping the extension).
3. The planner allocates a contiguous cluster run for every ISO, flags each stream **NoFatChain**, writes a File directory entry (0x85), Stream Extension (0xC0) and as many File Name entries (0xC1) as needed, calculates `SetChecksum` and `NameHash`, and marks all allocated clusters in the allocation bitmap. Extra root-directory clusters are FAT-chained automatically and entry sets may cross cluster boundaries, as permitted by exFAT.
4. The install writes the partition table, GRUB, exFAT structures and the full VTOYEFI image. Only then does the **Copying ISO files** stage begin: each ISO is read from its Android document URI in 512 KiB chunks and written straight into its preallocated clusters, with padding to a 512-byte boundary at the end. A source that ends early or grows beyond its reported size fails the install.
5. After syncing, PowerBoot verifies sampled boot sector/GPT/core/exFAT/VTOYEFI regions plus each ISO's directory entry bytes and first 512 bytes. It does **not** read back or hash every byte of the copied ISOs.

There is no separate FAT chain for file data (that is what the NoFatChain flag means). Only the root directory extension uses additional FAT entries beyond the metadata the base formatter already creates. The source files are never modified and no temporary copy is made on the phone.

## Bundled files and integrity

All Ventoy files under `app/src/main/assets/ventoy/` come unmodified from `ventoy-1.1.19-linux.tar.gz` (archive SHA-256 `7eaa775fc5ecaef75ee81b5f0e98c976560db8e1d4032190ea8d70144da1e4a9`):

| File | SHA-256 |
|---|---|
| `boot.img` | `b57001cea0d773ecafbb81c6f96d1ff81b5c93da3eb10f1b28f52195a382da2d` |
| `core.img.xz` | `3c60a84b69b42b9bf2e66a41787eae9e60054a9f444e7a564dd5a4e7476c32af` |
| `ventoy.disk.img.xz` | `f05478fa2419bfd6dff63d734a631d0478e336fd037cea085f46b6ffb3d6c783` |
| decompressed `core.img` | `6859cac8791ddddf96baa60b914efa2ef1a5b2d51c4ce91dc190eff5ffbccd23` |
| decompressed `ventoy.disk.img` | `3fa7895d8128cd9965e674c8eeb01737d20e3271ee3f9888e2715840139b6d4f` |

`VentoyAssets` checks these digests every time it loads the payload, and the installer samples the written partition table, bootloader, exFAT metadata, EFI image and copied-ISO directory entries/first sectors to verify that the drive kept the writes.

## After installation

Ventoy boots ISO files placed on its data partition. With PowerBoot 1.2.0's direct copy, those files are already there when the result screen says **Multi-ISO drive ready**:

1. Check the result's list of copied ISO files. Unplug the drive; you do not need to reconnect it to Android and the second partition does not have to be mountable there.
2. Boot the target PC. Select the USB drive in the firmware boot menu, then select one of the copied ISOs from Ventoy's menu. Files larger than 4 GiB fit because the data partition is exFAT.
3. To add more ISOs later, connect the drive to a PC and copy them into the exFAT partition labelled **Ventoy**, or run a fresh Ventoy install in PowerBoot with a new ISO queue (a fresh install erases the drive). No reformatting is needed just to add an ISO.

If you chose **Install Ventoy** with no ISOs selected, the result still explains how to copy them later from a PC. PowerBoot also tells you if the selected files don't fit, the source changed while copying, or the ISO ended early; the drive is then incomplete and should be prepared again.

PowerBoot does not download ISOs or validate whether a given ISO is Ventoy-compatible. Boot success also depends on the PC's firmware, Secure Boot state, and the image. On a Secure Boot PC the first Ventoy boot may require enrolling Ventoy's key in MOK Manager.

## Credits

- Upstream Ventoy 1.1.19 by the Ventoy project and contributors (GPL-3.0): <https://github.com/ventoy/Ventoy>.
- The exFAT builder and install sequence were adapted from [Ventoid](https://github.com/GPLaider/Ventoid) (GPL-3.0-only); see [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md).
