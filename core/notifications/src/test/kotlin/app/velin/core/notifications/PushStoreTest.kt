package app.velin.core.notifications

import java.io.File
import java.nio.file.Files
import javax.crypto.KeyGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PushStoreTest {
    private val dir = Files.createTempDirectory("push").toFile()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test
    fun stateSurvivesARestartEncrypted() {
        val file = File(dir, "push.v1")
        val state = PushState("secret-identifier", listOf("user1", "user2"), "last", 42, 30)
        PushStore(file) { key }.update { state }
        assertEquals(state, PushStore(file) { key }.read())
        assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains("secret-identifier"))
    }

    @Test
    fun anUnreadableFileIsDeletedAndStartsOver() {
        val file = File(dir, "push.v1")
        PushStore(file) { key }.update { it.copy(identifier = "id") }
        val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        assertEquals(PushState(), PushStore(file) { other }.read())
        assertFalse(file.exists())
    }
}
