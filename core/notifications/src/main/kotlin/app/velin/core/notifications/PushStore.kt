package app.velin.core.notifications

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.json.JSONObject

/**
 * Upstream SseStorage.kt. [users] holds every user registered for [identifier], in registration order, so more
 * accounts can share one connection later. [lastCheckMillis] is the last missed-notification download or connect.
 */
internal data class PushState(
    val identifier: String? = null,
    val users: List<String> = emptyList(),
    val lastProcessed: String? = null,
    val lastCheckMillis: Long = 0,
    val timeoutSeconds: Long = SseProtocol.DEFAULT_TIMEOUT_SECONDS,
)

/**
 * The identifier lets anyone read this device's notification metadata, so the whole state is encrypted with a
 * non-exportable Keystore key of its own. A file that fails to decrypt is deleted, and push registers again.
 */
internal class PushStore(file: File, private val key: () -> SecretKey) {
    private val file = AtomicFile(file)
    private var cached: PushState? = null

    @Synchronized fun read(): PushState = cached ?: load().also { cached = it }

    @Synchronized fun update(change: (PushState) -> PushState): PushState {
        val next = change(read())
        if (next != cached) write(next)
        cached = next
        return next
    }

    private fun load(): PushState {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return PushState()
        return try {
            val encrypted = file.openRead().use { it.readBytes() }
            require(encrypted.size in 29..64 * 1024 && encrypted[0] == 1.toByte())
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, encrypted.copyOfRange(1, 13)))
            cipher.updateAAD(AAD)
            parse(String(cipher.doFinal(encrypted, 13, encrypted.size - 13), Charsets.UTF_8))
        } catch (_: Exception) {
            file.delete()
            PushState()
        }
    }

    private fun write(state: PushState) {
        val plaintext = JSONObject()
            .put("identifier", state.identifier ?: JSONObject.NULL)
            .put("users", JSONArray(state.users))
            .put("lastProcessed", state.lastProcessed ?: JSONObject.NULL)
            .put("lastCheck", state.lastCheckMillis)
            .put("timeout", state.timeoutSeconds)
            .toString().toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(AAD)
        val encrypted = byteArrayOf(1) + cipher.iv + cipher.doFinal(plaintext)
        plaintext.fill(0)
        val stream = file.startWrite()
        try { stream.write(encrypted); file.finishWrite(stream) }
        catch (e: Exception) { file.failWrite(stream); throw e }
    }

    private fun parse(json: String): PushState {
        val root = JSONObject(json)
        val users = root.getJSONArray("users")
        return PushState(
            identifier = if (root.isNull("identifier")) null else root.getString("identifier"),
            users = (0 until users.length()).map { users.getString(it) },
            lastProcessed = if (root.isNull("lastProcessed")) null else root.getString("lastProcessed"),
            lastCheckMillis = root.getLong("lastCheck"),
            timeoutSeconds = root.getLong("timeout"),
        )
    }

    private companion object {
        val AAD = "velin.push.v1".toByteArray()
    }
}

/** Same pattern as the credential key in :core:data, with its own alias. */
internal object PushKey {
    private const val ALIAS = "app.velin.push.v1"
    @Synchronized fun get(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(false).setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }
}
