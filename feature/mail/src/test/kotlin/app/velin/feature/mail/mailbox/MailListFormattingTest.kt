package app.velin.feature.mail.mailbox

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MailListFormattingTest {
    @Test
    fun parsesValidHexColors() {
        assertEquals(Color(0xFF2196F3), parseHexColor("#2196f3"))
        assertEquals(Color(0xFF2196F3), parseHexColor("2196F3"))
    }

    @Test
    fun rejectsInvalidHexColors() {
        assertNull(parseHexColor("#fff"))
        assertNull(parseHexColor("#12345g"))
        assertNull(parseHexColor(""))
    }

    @Test
    fun picksReadableLabelText() {
        assertEquals(Color.Black, contentColorFor(Color(0xFFFFEB3B)))
        assertEquals(Color.White, contentColorFor(Color(0xFF1B3466)))
    }

    @Test
    fun capsUnreadBadge() {
        assertEquals("7", unreadBadge(7))
        assertEquals("999", unreadBadge(999))
        assertEquals("999+", unreadBadge(1000))
    }
}
