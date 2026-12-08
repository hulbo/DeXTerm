package kr.hulbo.deskterm.data

import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.UserInfo
import java.io.File
import java.util.Base64

/**
 * 신뢰한 서버 호스트 키 목록(OpenSSH 의 known_hosts 에 해당).
 * 한 줄에 `호스트 키종류 base64` 형식으로 저장한다.
 */
class KnownHostsStore(private val file: File) {

    data class Entry(val host: String, val type: String, val key: String)

    private val entries = ArrayList<Entry>().apply { addAll(load()) }

    @Synchronized
    fun check(host: String, type: String, key: String): Int {
        val same = entries.filter { it.host == host && it.type == type }
        return when {
            same.any { it.key == key } -> HostKeyRepository.OK
            same.isNotEmpty() -> HostKeyRepository.CHANGED
            else -> HostKeyRepository.NOT_INCLUDED
        }
    }

    @Synchronized
    fun add(host: String, type: String, key: String) {
        entries.removeAll { it.host == host && it.type == type }
        entries.add(Entry(host, type, key))
        persist()
    }

    @Synchronized
    fun remove(host: String, type: String?) {
        entries.removeAll { it.host == host && (type == null || it.type == type) }
        persist()
    }

    @Synchronized
    fun all(): List<Entry> = entries.toList()

    @Synchronized
    fun clear() {
        entries.clear()
        persist()
    }

    private fun persist() {
        val text = entries.joinToString("\n") { "${it.host} ${it.type} ${it.key}" }
        AtomicFile.write(file, text.toByteArray(Charsets.UTF_8))
    }

    private fun load(): List<Entry> = try {
        if (!file.exists()) emptyList()
        else file.readLines(Charsets.UTF_8).mapNotNull { line ->
            val p = line.trim().split(' ')
            if (p.size >= 3) Entry(p[0], p[1], p[2]) else null
        }
    } catch (e: Exception) {
        emptyList()
    }
}

/**
 * 접속 한 번 동안 JSch 에 넘기는 호스트 키 검사기.
 * 처음 보는 키·바뀐 키를 만나면 [pending] 에 내용을 적어 두고, 사용자에게 물을 때 그 정보를 보여 준다.
 */
class HostKeyVerifier(private val store: KnownHostsStore) : HostKeyRepository {

    class Pending(val host: String, val type: String, val fingerprint: String, val changed: Boolean)

    @Volatile
    var pending: Pending? = null
        private set

    override fun check(host: String, key: ByteArray): Int {
        val type = KeyTools.blobType(key)
        val r = store.check(host, type, Base64.getEncoder().encodeToString(key))
        pending = if (r == HostKeyRepository.OK) null
        else Pending(host, type, KeyTools.fingerprint(key), r == HostKeyRepository.CHANGED)
        return r
    }

    override fun add(hostkey: HostKey, ui: UserInfo?) {
        store.add(hostkey.host, hostkey.type, hostkey.key)
    }

    override fun remove(host: String, type: String?) = store.remove(host, type)

    override fun remove(host: String, type: String?, key: ByteArray?) = store.remove(host, type)

    override fun getKnownHostsRepositoryID(): String = "deskterm-known-hosts"

    override fun getHostKey(): Array<HostKey> = toHostKeys(store.all())

    override fun getHostKey(host: String?, type: String?): Array<HostKey> =
        toHostKeys(store.all().filter { (host == null || it.host == host) && (type == null || it.type == type) })

    private fun toHostKeys(list: List<KnownHostsStore.Entry>): Array<HostKey> =
        list.mapNotNull { runCatching { HostKey(it.host, Base64.getDecoder().decode(it.key)) }.getOrNull() }
            .toTypedArray()
}
