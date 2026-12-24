iPXE 2.0.0 UEFI network boot files
==================================

These files are copied unmodified from the official iPXE v2.0.0 release archive:

  https://github.com/ipxe/ipxe/releases/download/v2.0.0/ipxeboot.tar.gz
  SHA-256 01a526d4cc791fc30362259c609d6c506cc64a7bdff51b9a5eb788354e17eee1
  Published 2026-03-06

Bundled files and SHA-256:

  x86_64/ipxe.efi              868aa34057ff416ebf2fdfb5781de035e2c540477c04039198a9f8a9c6130034  1,148,416 bytes
  x86_64-sb/ipxe.efi            6558e37887516b246d6a97122e8d18bedfe4197b7ba7f67bf1bf102a16678d33   397,160 bytes
  x86_64-sb/shimx64.efi         83ad71c7d4f2cf328b75b653d09bf3bea5f29bee2e67ca058f37d83c07133885 1,038,920 bytes
  arm64/ipxe.efi                a9cb6df506a68f3afa4bb94cf6cb8e3862a5a2ff3bf1d8027fea83f7e1d49217  1,181,696 bytes
  arm64-sb/ipxe.efi             01b2438e6dc354c343590c308f1d4f000bc098be4d2237540432023abdbddcb8   438,120 bytes
  arm64-sb/shimaa64.efi         8c13ca9078279c4012dc26dbd095bbebd54553db88af0b67a76b1641cf7b1a87 1,050,192 bytes

The signed variants (x86_64-sb, arm64-sb) come from the same archive. On a
Secure Boot PC the firmware loads the shim (shimx64.efi or shimaa64.efi),
which loads ipxe.efi from the same directory. Secure Boot can still refuse
the ISO/IMG's own bootloader after iPXE runs; disable Secure Boot on the PC
for unsigned images.

iPXE is free software: it is licensed under the GNU General Public License
(GPL) version 2 (or, at your option, any later version). The full source and
licence are available at https://ipxe.org and
https://github.com/ipxe/ipxe. PowerBoot only serves these unmodified binaries
over the user's local network in its experimental Network boot mode.
