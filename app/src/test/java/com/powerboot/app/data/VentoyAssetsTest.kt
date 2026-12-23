package com.powerboot.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class VentoyAssetsTest {
    @Test
    fun bundledPayloadDecompressesAndMatchesOfficialVentoy115Hashes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val payload = VentoyAssets.load(context.assets)

        assertEquals("1.1.19", payload.version)
        assertEquals(512, payload.bootImg.size)
        assertEquals(1_048_064, payload.coreImg.size)
        assertEquals(33_554_432, payload.ventoyDiskImg.size)
        assertEquals(
            "b57001cea0d773ecafbb81c6f96d1ff81b5c93da3eb10f1b28f52195a382da2d",
            sha256(payload.bootImg),
        )
        assertEquals(
            "6859cac8791ddddf96baa60b914efa2ef1a5b2d51c4ce91dc190eff5ffbccd23",
            sha256(payload.coreImg),
        )
        assertEquals(
            "3fa7895d8128cd9965e674c8eeb01737d20e3271ee3f9888e2715840139b6d4f",
            sha256(payload.ventoyDiskImg),
        )
        for (marker in listOf("BOOTX64.EFI", "fbx64.efi", "mmx64.efi", "grubx64_real.efi", "VTOYEFI")) {
            assertTrue("EFI image should contain $marker", containsMarker(payload.ventoyDiskImg, marker))
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun containsMarker(haystack: ByteArray, marker: String): Boolean =
        containsBytes(haystack, marker.toByteArray(Charsets.US_ASCII)) ||
            containsBytes(haystack, marker.toByteArray(Charsets.UTF_16LE))

    private fun containsBytes(haystack: ByteArray, pattern: ByteArray): Boolean {
        var matched = 0
        for (byte in haystack) {
            if (byte == pattern[matched]) {
                matched++
                if (matched == pattern.size) return true
            } else {
                matched = if (byte == pattern[0]) 1 else 0
            }
        }
        return false
    }
}
