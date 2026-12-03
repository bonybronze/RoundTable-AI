package com.core.vrm

import com.core.avatar.AvatarEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class VrmAvatarProviderTest {

    @Test
    fun `validateRemoteVrmUrl enforces https url`() {
        val url = VrmAvatarProvider.validateRemoteVrmUrl(
            "  https://raw.githubusercontent.com/pixiv/three-vrm/dev/packages/three-vrm/examples/models/VRM1_Constraint_Twist_Sample.vrm  "
        )
        assertTrue(url.startsWith("https://"))
        assertTrue(runCatching { VrmAvatarProvider.validateRemoteVrmUrl("") }.isFailure)
        assertTrue(runCatching { VrmAvatarProvider.validateRemoteVrmUrl("http://example.com/a.vrm") }.isFailure)
        assertTrue(runCatching { VrmAvatarProvider.validateRemoteVrmUrl("file:///sdcard/a.vrm") }.isFailure)
    }

    @Test
    fun `extractVrmsFromZip handles BOOTH zip archives and loadLocalVrms reads them back`() {
        val tempDir = Files.createTempDirectory("vrm_provider_test").toFile()
        try {
            val zipWithVrm = File(tempDir, "booth_avatar.zip")
            val storeRoot = File(tempDir, "store")
            ZipOutputStream(zipWithVrm.outputStream()).use { zos ->
                zos.putNextEntry(ZipEntry("README.txt"))
                zos.write("terms".toByteArray())
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("__MACOSX/._ModelA.vrm"))
                zos.write(buildGlbVrm("""{"extensions":{"VRM":{"meta":{"title":"Junk"}}}}"""))
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("Model/Casual.vrm"))
                zos.write(buildGlbVrm("""{"extensions":{"VRM":{"meta":{"title":"BOOTH 角色","author":"Creator"}}}}"""))
                zos.closeEntry()
            }

            val extracted = VrmAvatarProvider.extractVrmsFromZip(zipWithVrm, storeRoot, "本地导入")
            assertEquals(1, extracted.size)
            assertEquals("BOOTH 角色", extracted[0].name)
            assertEquals(AvatarEngine.VRM, extracted[0].engine)
            assertEquals(true, extracted[0].isLocal)

            val reloaded = VrmAvatarProvider.loadLocalVrms(storeRoot)
            assertEquals(1, reloaded.size)
            assertEquals("BOOTH 角色", reloaded[0].name)

            val zipNoVrm = File(tempDir, "no_vrm.zip")
            ZipOutputStream(zipNoVrm.outputStream()).use { zos ->
                zos.putNextEntry(ZipEntry("outfit.vroidcustomitem"))
                zos.write(byteArrayOf(1, 2, 3))
                zos.closeEntry()
            }
            assertTrue(
                runCatching { VrmAvatarProvider.extractVrmsFromZip(zipNoVrm, storeRoot, "本地导入") }.isFailure
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun buildGlbVrm(json: String): ByteArray {
        var jsonBytes = json.toByteArray(Charsets.UTF_8)
        val pad = (4 - (jsonBytes.size % 4)) % 4
        if (pad > 0) jsonBytes += ByteArray(pad) { 0x20 }
        val totalLen = 12 + 8 + jsonBytes.size
        val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0x46546C67)
        buf.putInt(2)
        buf.putInt(totalLen)
        buf.putInt(jsonBytes.size)
        buf.putInt(0x4E4F534A)
        buf.put(jsonBytes)
        return buf.array()
    }
}
