package com.powerboot.app.data

import android.content.res.AssetManager
import org.tukaani.xz.XZInputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale

/** Verified, decompressed Ventoy 1.1.19 payload ready to write. */
class VentoyPayload(
    val version: String,
    val bootImg: ByteArray,
    val coreImg: ByteArray,
    val ventoyDiskImg: ByteArray,
) {
    val totalBytes: Long
        get() = bootImg.size + coreImg.size + ventoyDiskImg.size.toLong()
}

/**
 * Loads the official Ventoy 1.1.19 assets bundled under assets/ventoy/.
 * The decompressed content is checked against pinned SHA-256 digests on every load,
 * so a damaged APK or modified asset is rejected before anything is written to a drive.
 */
object VentoyAssets {
    const val VERSION = "1.1.19"
    const val CORE_IMAGE_BYTES = 1_048_064
    const val EFI_IMAGE_BYTES = 33_554_432

    private const val BOOT_IMAGE_BYTES = 512
    private const val BOOT_IMAGE_SHA256 = "b57001cea0d773ecafbb81c6f96d1ff81b5c93da3eb10f1b28f52195a382da2d"
    private const val CORE_IMAGE_SHA256 = "6859cac8791ddddf96baa60b914efa2ef1a5b2d51c4ce91dc190eff5ffbccd23"
    private const val EFI_IMAGE_SHA256 = "3fa7895d8128cd9965e674c8eeb01737d20e3271ee3f9888e2715840139b6d4f"
    private const val VERSION_SHA256 = "95e54737b8ae6c1fca5a07bf0abd75d0d9ba08c164eaa6721341c08a93fb62c4"

    @Throws(IOException::class)
    fun load(assetManager: AssetManager): VentoyPayload {
        val versionBytes = readAsset(assetManager, "ventoy/version")
        verify("version", versionBytes, 7, VERSION_SHA256)
        val version = versionBytes.toString(Charsets.UTF_8).trim()
        if (version != VERSION) {
            throw IOException("Unsupported bundled Ventoy version '$version' (expected $VERSION).")
        }

        val bootImg = readAsset(assetManager, "ventoy/boot.img")
        verify("boot.img", bootImg, BOOT_IMAGE_BYTES, BOOT_IMAGE_SHA256)
        val coreImg = decompressAsset(assetManager, "ventoy/core.img.xz", CORE_IMAGE_BYTES)
        verify("core.img", coreImg, CORE_IMAGE_BYTES, CORE_IMAGE_SHA256)
        val ventoyDiskImg = decompressAsset(assetManager, "ventoy/ventoy.disk.img.xz", EFI_IMAGE_BYTES)
        verify("ventoy.disk.img", ventoyDiskImg, EFI_IMAGE_BYTES, EFI_IMAGE_SHA256)
        return VentoyPayload(version, bootImg, coreImg, ventoyDiskImg)
    }

    private fun readAsset(assetManager: AssetManager, path: String): ByteArray =
        assetManager.open(path).use { it.readBytes() }

    private fun decompressAsset(assetManager: AssetManager, path: String, expectedSize: Int): ByteArray {
        val output = ByteArray(expectedSize)
        try {
            assetManager.open(path).use { raw ->
                XZInputStream(raw).use { xz ->
                    var offset = 0
                    while (offset < expectedSize) {
                        val count = xz.read(output, offset, expectedSize - offset)
                        if (count < 0) break
                        if (count > 0) offset += count
                    }
                    if (offset != expectedSize || xz.read() != -1) {
                        throw IOException("Bundled $path didn't decompress to the expected $expectedSize bytes.")
                    }
                }
            }
        } catch (e: IOException) {
            throw IOException("Couldn't read bundled Ventoy asset $path: ${e.message}", e)
        }
        return output
    }

    private fun verify(name: String, bytes: ByteArray, expectedSize: Int, expectedSha256: String) {
        if (bytes.size != expectedSize) {
            throw IOException("Bundled Ventoy $name has the wrong size (${bytes.size} instead of $expectedSize bytes).")
        }
        val actual = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(Locale.US, it) }
        if (!actual.equals(expectedSha256, ignoreCase = true)) {
            throw IOException(
                "Bundled Ventoy $name failed its integrity check. Reinstall PowerBoot and try again.",
            )
        }
    }
}

