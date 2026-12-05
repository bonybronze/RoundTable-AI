package com.ui.agent.live2d

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Live2DPreviewStoreTest {

    @Test
    fun `sanitize avoids collisions for CJK and special-character skin ids`() {
        val tingyun = Live2DPreviewStore.sanitize("停云")
        val witch = Live2DPreviewStore.sanitize("魔女")
        val ellen = Live2DPreviewStore.sanitize("【FREE無料】 live2dモデル エレン・ジョーEllen Joe")
        val march = Live2DPreviewStore.sanitize("March 7th")
        val ascii = Live2DPreviewStore.sanitize("a")
        val asciiSub = Live2DPreviewStore.sanitize("a_b")

        val all = listOf(tingyun, witch, ellen, march, ascii, asciiSub)
        assertEqualsDistinctCount(all)
        all.forEach { value ->
            assertTrue("Expected ASCII safe prefix, got $value", Regex("^[a-zA-Z0-9_-]+$").matches(value))
        }
        assertFalse(
            "Prefix of 'a' must not match 'a_b' file naming",
            "${asciiSub}_key.png".startsWith("${ascii}_")
        )
    }

    private fun assertEqualsDistinctCount(values: List<String>) {
        assertTrue("Expected distinct sanitized ids: $values", values.toSet().size == values.size)
    }
}
