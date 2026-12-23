Ventoy 1.1.19 boot assets bundled with PowerBoot
================================================

These files are taken unmodified from the official Ventoy 1.1.19 Linux release:
  https://github.com/ventoy/Ventoy/releases/tag/v1.1.19
  ventoy-1.1.19-linux.tar.gz
  SHA-256: 7eaa775fc5ecaef75ee81b5f0e98c976560db8e1d4032190ea8d70144da1e4a9

Included:
  boot.img            (from boot/boot.img)             512 bytes
  core.img.xz         (from boot/core.img.xz)          455,144 bytes
  ventoy.disk.img.xz  (from ventoy/ventoy.disk.img.xz) 13,397,912 bytes
  version             (from ventoy/version)            "1.1.19"
  README.upstream.txt (from README)

Decompressed images (PowerBoot verifies these hashes at runtime):
  core.img            1,048,064 bytes
    SHA-256 6859cac8791ddddf96baa60b914efa2ef1a5b2d51c4ce91dc190eff5ffbccd23
  ventoy.disk.img     33,554,432 bytes (32 MiB VTOYEFI partition image)
    SHA-256 3fa7895d8128cd9965e674c8eeb01737d20e3271ee3f9888e2715840139b6d4f

The VTOYEFI image includes Ventoy's Secure Boot chain. First boot on a Secure
Boot PC may require enrolling Ventoy's key via MOK Manager.

Ventoy is free software licensed under the GNU General Public License v3.0.
Copyright belongs to the Ventoy project and its contributors.
Project home: https://www.ventoy.net/  •  https://github.com/ventoy/Ventoy

PowerBoot is an independent project and is not affiliated with or endorsed by
the Ventoy project.

