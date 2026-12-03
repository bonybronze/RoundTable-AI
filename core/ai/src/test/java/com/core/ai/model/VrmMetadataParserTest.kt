package com.core.ai.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class VrmMetadataParserTest {

    @Test
    fun `parses VRM 0_x binary header and title`() {
        val bytes = buildGlb("""{"extensions":{"VRM":{"meta":{"title":"琉璃猫娘","author":"Yetote"}}}}""")
        val meta = VrmMetadataParser.parse(ByteArrayInputStream(bytes))
        assertEquals("0.x", meta.specVersion)
        assertEquals("琉璃猫娘", meta.title)
        assertEquals("Yetote", meta.author)
    }

    @Test
    fun `parses VRM 1_0 binary header and authors`() {
        val bytes = buildGlb("""{"extensions":{"VRMC_vrm":{"specVersion":"1.0","meta":{"name":"Star Avatar","authors":["Alice","Bob"]}}}}""")
        val meta = VrmMetadataParser.parse(ByteArrayInputStream(bytes))
        assertEquals("1.0", meta.specVersion)
        assertEquals("Star Avatar", meta.title)
        assertEquals("Alice / Bob", meta.author)
    }

    @Test
    fun `rejects non-glTF or plain glTF without VRM extension`() {
        val badMagic = "NOTGLTF123456789012345".toByteArray()
        val r1 = runCatching { VrmMetadataParser.parse(ByteArrayInputStream(badMagic)) }
        assertTrue(r1.isFailure)

        val plainGlb = buildGlb("""{"asset":{"version":"2.0"}}""")
        val r2 = runCatching { VrmMetadataParser.parse(ByteArrayInputStream(plainGlb)) }
        assertTrue(r2.isFailure)
    }

    private fun buildGlb(json: String): ByteArray {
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
