package kr.hulbo.deskterm.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** 앱에 등록한 SSH 키 한 개의 메타데이터. 개인키 본문은 따로(암호화해서) 저장한다. */
data class KeyEntry(
    val id: String,
    val name: String,
    val type: String,
    val fingerprint: String,
    val publicKey: String,
    /** 개인키 파일 자체가 암호(passphrase)로 잠겨 있는지. */
    val encrypted: Boolean,
    /** 사용자가 "암호 기억"을 고르면 키스토어로 암호화한 passphrase. */
    val encryptedPassphrase: String?,
    val created: Long,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("type", type); put("fingerprint", fingerprint)
        put("publicKey", publicKey); put("encrypted", encrypted)
        put("encryptedPassphrase", encryptedPassphrase ?: JSONObject.NULL); put("created", created)
    }

    companion object {
        fun fromJson(o: JSONObject) = KeyEntry(
            id = o.getString("id"),
            name = o.optString("name"),
            type = o.optString("type"),
            fingerprint = o.optString("fingerprint"),
            publicKey = o.optString("publicKey"),
            encrypted = o.optBoolean("encrypted"),
            encryptedPassphrase = if (o.isNull("encryptedPassphrase")) null else o.optString("encryptedPassphrase"),
            created = o.optLong("created"),
        )
    }
}

/**
 * SSH 키 저장소.
 * - `keys/index.json` : 메타데이터
 * - `keys/<id>.key`   : 개인키 본문(안드로이드 키스토어로 암호화)
 */
class KeyRepository(private val dir: File) {

    private val index = File(dir, "index.json")
    private val _keys = MutableStateFlow(load())
    val keys: StateFlow<List<KeyEntry>> = _keys

    fun get(id: String?): KeyEntry? = id?.let { k -> _keys.value.firstOrNull { it.id == k } }

    fun generate(name: String, type: String, bits: Int): KeyEntry {
        val g = KeyTools.generate(type, name, bits)
        return store(name, g.privateKey, g.parsed, null)
    }

    /**
     * 개인키를 가져온다. 암호로 잠긴 키면 [passphrase] 가 필요하다.
     * [rememberPassphrase] 면 접속할 때 다시 묻지 않도록 암호를 키스토어로 암호화해 둔다.
     */
    fun import(name: String, content: ByteArray, passphrase: String?, rememberPassphrase: Boolean): KeyTools.ParseResult {
        val r = KeyTools.parse(content, passphrase, name)
        if (r is KeyTools.ParseResult.Ok) {
            val encPass = if (r.key.wasEncrypted && rememberPassphrase && passphrase != null) {
                SecretBox.encryptString(passphrase)
            } else null
            store(name, content, r.key, encPass)
        }
        return r
    }

    private fun store(name: String, privateKey: ByteArray, parsed: KeyTools.Parsed, encPass: String?): KeyEntry {
        val id = UUID.randomUUID().toString()
        AtomicFile.write(File(dir, "$id.key"), SecretBox.encrypt(privateKey).toByteArray(Charsets.US_ASCII))
        val entry = KeyEntry(
            id = id,
            name = name.ifBlank { parsed.type },
            type = parsed.type,
            fingerprint = parsed.fingerprint,
            publicKey = parsed.publicKey,
            encrypted = parsed.wasEncrypted,
            encryptedPassphrase = encPass,
            created = System.currentTimeMillis(),
        )
        commit(_keys.value + entry)
        return entry
    }

    fun privateKey(id: String): ByteArray? {
        val f = File(dir, "$id.key")
        if (!f.exists()) return null
        return SecretBox.decrypt(f.readText(Charsets.US_ASCII))
    }

    fun passphrase(entry: KeyEntry): String? = SecretBox.decryptString(entry.encryptedPassphrase)

    @Synchronized
    fun rename(id: String, name: String) =
        commit(_keys.value.map { if (it.id == id) it.copy(name = name) else it })

    @Synchronized
    fun delete(id: String) {
        File(dir, "$id.key").delete()
        commit(_keys.value.filterNot { it.id == id })
    }

    @Synchronized
    private fun commit(list: List<KeyEntry>) {
        _keys.value = list
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        AtomicFile.write(index, arr.toString(2).toByteArray(Charsets.UTF_8))
    }

    private fun load(): List<KeyEntry> = try {
        if (!index.exists()) emptyList()
        else {
            val arr = JSONArray(index.readText(Charsets.UTF_8))
            (0 until arr.length()).map { KeyEntry.fromJson(arr.getJSONObject(it)) }
        }
    } catch (e: Exception) {
        emptyList()
    }
}
