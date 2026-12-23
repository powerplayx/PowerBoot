# Third-party notices

PowerBoot is licensed under the GNU General Public License v3.0 (see [LICENSE](LICENSE)). It includes or adapts the following third-party works.

## Ventoy 1.1.19

- **Project:** [ventoy/Ventoy](https://github.com/ventoy/Ventoy) — <https://www.ventoy.net>
- **Licence:** GNU General Public License v3.0
- **Bundled files:** `boot.img`, `core.img.xz`, `ventoy.disk.img.xz`, `version` and `README.upstream.txt` under `app/src/main/assets/ventoy/`
- **Source release:** `ventoy-1.1.19-linux.tar.gz`, published 2026-12-04, SHA-256 `7eaa775fc5ecaef75ee81b5f0e98c976560db8e1d4032190ea8d70144da1e4a9`
- **Changes:** none. The files are copied unmodified from the upstream archive. PowerBoot decompresses the `.xz` files at runtime and checks their SHA-256 against pinned values.
- **Trademarks/affiliation:** Ventoy is the name of the upstream project. PowerBoot is independent and is not affiliated with or endorsed by Ventoy.

The boot and VTOYEFI images contain additional upstream components (including GRUB, shim and Ventoy's runtime tools) under their respective compatible licences. Their attribution and licence information is maintained by the Ventoy project. The upstream README is bundled at `app/src/main/assets/ventoy/README.upstream.txt`; the full GPL-3.0 text is in [LICENSE](LICENSE) and `app/src/main/assets/LICENSE.txt`.

## Ventoid

- **Project:** [GPLaider/Ventoid](https://github.com/GPLaider/Ventoid)
- **Licence:** GPL-3.0-only
- **Use:** the exFAT layout constants/builder and the overall Ventoy installation sequence in `app/src/main/java/com/powerboot/app/core/VentoyExFatFormatter.kt` and `VentoyInstaller.kt` were adapted from Ventoid's `ExFatFormatter.kt` and `VentoyInstaller.kt`, with modifications for PowerBoot's block-device layer, streaming asset loader, layout validation, randomised disk/partition identifiers and progress reporting.
- **Copyright:** Ventoid contributors. Ventoid's GPL-3.0 licence text is available at <https://github.com/GPLaider/Ventoid/blob/master/LICENSE>.

## XZ for Java

- **Project:** [tukaani-project/xz-java](https://tukaani.org/xz/java.html) (Maven `org.tukaani:xz:1.10`)
- **Licence:** public domain
- **Use:** decompresses the bundled Ventoy `.xz` assets at runtime.

## AndroidX, Jetpack Compose, Kotlin and Kotlin Coroutines

Used under their respective open-source licences. Their notices are included by the Gradle dependency metadata.

