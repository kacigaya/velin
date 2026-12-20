package app.velin.core.notifications

import app.velin.core.domain.ElementId
import app.velin.core.domain.EntityId
import app.velin.core.domain.ListId
import app.velin.core.domain.MailId
import kotlin.random.Random
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SseProtocolTest {
    @Test
    fun bodyListsTheIdentifierAndEachUser() {
        val body = JSONObject(SseProtocol.body("id+/=", listOf("user1", "user2"), Random(1)))
        assertEquals("0", body.getString("1353"))
        assertEquals("id+/=", body.getString("1354"))
        val users = body.getJSONArray("1355")
        assertEquals(listOf("user1", "user2"), (0 until users.length()).map { users.getJSONObject(it).getString("1351") })
        assertTrue(users.getJSONObject(0).getString("1350").matches(Regex("[A-Za-z0-9_-]{6}")))
        assertThrows(IllegalArgumentException::class.java) { SseProtocol.body("id", emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { SseProtocol.body("id", listOf("a&b")) }
    }

    @Test
    fun urlsEncodeTheSecretIdentifier() {
        assertEquals("https://app.tuta.com/sse?_body=%7B%22a%22%3A1%7D", SseProtocol.url("https://app.tuta.com", """{"a":1}"""))
        // base64url of the UTF-8 bytes of "ab+/c=", without padding.
        assertEquals("https://app.tuta.com/rest/sys/missednotification/YWIrL2M9", SseProtocol.missedUrl("https://app.tuta.com", "ab+/c="))
    }

    @Test
    fun linesFollowUpstreamSseClient() {
        assertEquals(SseLine.Heartbeat, SseProtocol.parse(""))
        assertEquals(SseLine.Heartbeat, SseProtocol.parse(": ping"))
        assertEquals(SseLine.Notification, SseProtocol.parse("data: notification"))
        assertEquals(SseLine.Timeout(30), SseProtocol.parse("data: heartbeatTimeout:30"))
        assertEquals(SseLine.Ignored, SseProtocol.parse("data: heartbeatTimeout:0"))
        assertEquals(SseLine.Ignored, SseProtocol.parse("data: heartbeatTimeout:x"))
        assertEquals(SseLine.Ignored, SseProtocol.parse("data: 12345"))
        assertEquals(SseLine.Ignored, SseProtocol.parse("data: other"))
    }

    @Test
    fun missedNotificationKeepsUserAddressAndMail() {
        val missed = SseProtocol.parseMissed("""{"1702":[
            {"1365":"a","1366":"me@tuta.com","1368":"user1","2319":[{"2316":"b","2317":"list","2318":"element"}]},
            {"1365":"c","1366":"me@tuta.com","1368":"user1","2319":[]}],
            "1703":[],"1722":"last-id"}""")
        assertEquals(listOf(
            MissedMail("user1", "me@tuta.com", MailId(EntityId(ListId("list"), ElementId("element")))),
            MissedMail("user1", "me@tuta.com", null)), missed.mails)
        assertEquals("last-id", missed.lastProcessed)
        assertNull(SseProtocol.parseMissed("""{"1702":[],"1722":null}""").lastProcessed)
    }

    @Test
    fun missedNotificationRejectsMalformedIds() {
        assertThrows(IllegalArgumentException::class.java) {
            SseProtocol.parseMissed("""{"1702":[{"1366":"a","1368":"user/1"}],"1722":null}""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            SseProtocol.parseMissed("""{"1702":[{"1366":"a","1368":"u","2319":[{"2317":"l:x","2318":"e"}]}],"1722":null}""")
        }
    }

    @Test
    fun reconnectWaitsBetweenThreeAndFiveQuartersOfTheTimeout() {
        val random = Random(7)
        repeat(1000) { assertTrue(SseProtocol.reconnectDelaySeconds(90, random) in 67..112) }
    }
}
