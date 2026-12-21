package app.velin.core.notifications

import app.velin.core.domain.ElementId
import app.velin.core.domain.EntityId
import app.velin.core.domain.ListId
import app.velin.core.domain.MailId
import java.net.URLEncoder
import java.util.Base64
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

internal sealed interface SseLine {
    data object Heartbeat : SseLine
    data class Timeout(val seconds: Long) : SseLine
    data object Notification : SseLine
    data object Ignored : SseLine
}

/** One NotificationInfo. [mail] is null for a mail the server did not name. */
internal data class MissedMail(val user: String, val address: String, val mail: MailId?)
internal data class MissedNotification(val mails: List<MissedMail>, val lastProcessed: String?)

/** The wire format of upstream SseClient.kt and TutanotaNotificationsHandler.kt. Attribute IDs: entities/sys/TypeModels.js. */
internal object SseProtocol {
    const val DEFAULT_TIMEOUT_SECONDS = 90L
    private val generatedId = Regex("[A-Za-z0-9_-]{1,64}")

    /**
     * SseClient.kt:172-190: SseConnectData (1353 _format, 1354 identifier, 1355 userIds) with GeneratedIdWrapper
     * (1350 _id, 1351 value). The model allows several users; the pinned release sends only the first.
     */
    fun body(identifier: String, users: List<String>, random: Random = Random.Default): String {
        require(users.isNotEmpty() && users.all { it.matches(generatedId) })
        val ids = JSONArray()
        users.forEach { ids.put(JSONObject().put("1350", aggregateId(random)).put("1351", it)) }
        return JSONObject().put("1353", "0").put("1354", identifier).put("1355", ids).toString()
    }

    fun url(origin: String, body: String): String = "$origin/sse?_body=" + URLEncoder.encode(body, "UTF-8")

    /** SseClient.kt:155-170. Lines without the data prefix are heartbeats; numeric data is ignored. */
    fun parse(line: String): SseLine {
        if (!line.startsWith("data: ")) return SseLine.Heartbeat
        val data = line.substring(6)
        if (data.startsWith("heartbeatTimeout:")) {
            val seconds = data.substringAfter(':').toLongOrNull() ?: return SseLine.Ignored
            return if (seconds in 1..3600) SseLine.Timeout(seconds) else SseLine.Ignored
        }
        return if (data == "notification") SseLine.Notification else SseLine.Ignored
    }

    /** TutanotaNotificationsHandler.kt:240-244: the element ID is the URL-safe base64 of the identifier's UTF-8 bytes. */
    fun missedUrl(origin: String, identifier: String): String = "$origin/rest/sys/missednotification/" +
        Base64.getUrlEncoder().withoutPadding().encodeToString(identifier.toByteArray(Charsets.UTF_8))

    /**
     * MissedNotification.kt: 1702 notificationInfos, 1722 lastProcessedNotificationId. NotificationInfo.kt: 1366 mailAddress,
     * 1368 userId, 2319 mailId as a list with at most one IdTupleWrapper (2317 listId, 2318 listElementId).
     */
    fun parseMissed(json: String): MissedNotification {
        val root = JSONObject(json)
        val infos = root.getJSONArray("1702")
        require(infos.length() <= 1000)
        val mails = (0 until infos.length()).map { index ->
            val info = infos.getJSONObject(index)
            val user = info.getString("1368")
            require(user.matches(generatedId))
            val address = info.optString("1366")
            require(address.length <= 254 && address.none { it.isISOControl() })
            val wrapper = info.optJSONArray("2319")?.takeIf { it.length() > 0 }?.getJSONObject(0)
            val mail = wrapper?.let {
                val list = it.getString("2317")
                val element = it.getString("2318")
                require(list.matches(generatedId) && element.matches(generatedId))
                MailId(EntityId(ListId(list), ElementId(element)))
            }
            MissedMail(user, address, mail)
        }
        val last = if (root.isNull("1722")) null else root.optString("1722").takeIf { it.isNotEmpty() }
        require(last == null || last.matches(generatedId))
        return MissedNotification(mails, last)
    }

    /** SseClient.kt:126-127: a random wait between 0.75 and 1.25 times the heartbeat timeout. */
    fun reconnectDelaySeconds(timeoutSeconds: Long, random: Random = Random.Default): Long =
        (random.nextLong(timeoutSeconds) + (timeoutSeconds * 1.5).toLong()) / 2

    /** SseClient.kt:192-196: a GeneratedIdWrapper aggregate ID is four random bytes, URL-safe base64. */
    private fun aggregateId(random: Random): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(random.nextBytes(4))
}
