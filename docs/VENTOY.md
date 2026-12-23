# Ventoy mode

PowerBoot can prepare a USB drive in two ways:

1. **Single image** — write one raw disk image or hybrid ISO directly to the drive (the original PowerBoot flow).
2. **Ventoy multi-ISO** — install Ventoy 1.1.19's boot chain and create an exFAT **Ventoy** data partition plus a 32 MB **VTOYEFI** partition. After reconnecting the drive, copy as many ISO files as you want onto the Ventoy partition and choose one from Ventoy's boot menu.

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

## Bundled files and integrity

All Ventoy files under `app/src/main/assets/ventoy/` come unmodified from `ventoy-1.1.19-linux.tar.gz` (archive SHA-256 `7eaa775fc5ecaef75ee81b5f0e98c976560db8e1d4032190ea8d70144da1e4a9`):

| File | SHA-256 |
|---|---|
| `boot.img` | `b57001cea0d773ecafbb81c6f96d1ff81b5c93da3eb10f1b28f52195a382da2d` |
| `core.img.xz` | `3c60a84b69b42b9bf2e66a41787eae9e60054a9f444e7a564dd5a4e7476c32af` |
| `ventoy.disk.img.xz` | `f05478fa2419bfd6dff63d734a631d0478e336fd037cea085f46b6ffb3d6c783` |
| decompressed `core.img` | `6859cac8791ddddf96baa60b914efa2ef1a5b2d51c4ce91dc190eff5ffbccd23` |
| decompressed `ventoy.disk.img` | `3fa7895d8128cd9965e674c8eeb01737d20e3271ee3f9888e2715840139b6d4f` |

`VentoyAssets` checks these digests every time it loads the payload, and the installer samples the written partition table, bootloader, exFAT metadata and EFI image to verify that the drive kept the writes.

## After installation

Ventoy itself is designed to boot ISO files copied to its data partition. PowerBoot therefore installs the boot environment first:

1. Unplug and reconnect the drive so Android mounts the new exFAT partition labelled **Ventoy**.
2. Copy your `.iso` files onto that partition with Android's Files app, a PC, or any file manager. Files larger than 4 GiB require exFAT, which PowerBoot creates.
3. Boot the target PC. Select the USB drive in the firmware boot menu, then select an ISO from Ventoy's menu.

PowerBoot does not download ISOs or validate whether a given ISO is Ventoy-compatible. Boot success also depends on the PC's firmware, Secure Boot state, and the image. On a Secure Boot PC the first Ventoy boot may require enrolling Ventoy's key in MOK Manager.

## Credits

- Upstream Ventoy 1.1.19 by the Ventoy project and contributors (GPL-3.0): <https://github.com/ventoy/Ventoy>.
- The exFAT builder and install sequence were adapted from [Ventoid](https://github.com/GPLaider/Ventoid) (GPL-3.0-only); see [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md).

