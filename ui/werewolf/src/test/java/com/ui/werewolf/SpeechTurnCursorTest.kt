package com.ui.werewolf

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechTurnCursorTest {

    @Test
    fun `点击快捷词后光标紧跟在快捷词末尾`() {
        val empty = TextFieldValue("")
        val first = insertAtCursor(empty, "3号")
        assertEquals("3号", first.text)
        assertEquals(TextRange(2), first.selection)

        val second = insertAtCursor(first, "查杀")
        assertEquals("3号查杀", second.text)
        assertEquals(TextRange(4), second.selection)
    }

    @Test
    fun `在正文中间点击快捷词会插在光标处且光标落到快捷词后面`() {
        val midCursor = TextFieldValue(
            text = "我怀疑是狼",
            selection = TextRange(3),
        )
        val inserted = insertAtCursor(midCursor, "5号")
        assertEquals("我怀疑5号是狼", inserted.text)
        assertEquals(TextRange(5), inserted.selection)
    }

    @Test
    fun `语音转写合并到光标位置并把光标停在识别文本之后`() {
        val partial = mergeDictationAtCursor("1号", "，大家投他", "是查")
        assertEquals("1号是查，大家投他", partial.text)
        assertEquals(TextRange(4), partial.selection)

        val finalUpdate = mergeDictationAtCursor("1号", "，大家投他", "是查杀")
        assertEquals("1号是查杀，大家投他", finalUpdate.text)
        assertEquals(TextRange(5), finalUpdate.selection)
    }
}
