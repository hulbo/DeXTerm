package kr.hulbo.deskterm.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import java.io.File

/** 저장된 호스트 목록 — 앱 전용 저장소의 `hosts.json` 한 파일에 둔다. */
class HostRepository(private val file: File) {

    private val _hosts = MutableStateFlow(load())
    val hosts: StateFlow<List<HostProfile>> = _hosts

    fun get(id: String): HostProfile? = _hosts.value.firstOrNull { it.id == id }

    @Synchronized
    fun save(p: HostProfile) {
        val list = _hosts.value.toMutableList()
        val i = list.indexOfFirst { it.id == p.id }
        if (i >= 0) list[i] = p else list.add(p)
        commit(list)
    }

    @Synchronized
    fun delete(id: String) = commit(_hosts.value.filterNot { it.id == id })

    @Synchronized
    fun touch(id: String) {
        val p = get(id) ?: return
        save(p.copy(lastUsed = System.currentTimeMillis()))
    }

    /** 키가 지워지면 그 키를 쓰던 호스트에서 연결을 끊는다. */
    @Synchronized
    fun detachKey(keyId: String) {
        commit(_hosts.value.map { if (it.keyId == keyId) it.copy(keyId = null) else it })
    }

    private fun commit(list: List<HostProfile>) {
        _hosts.value = list
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        AtomicFile.write(file, arr.toString(2).toByteArray(Charsets.UTF_8))
    }

    private fun load(): List<HostProfile> = try {
        if (!file.exists()) emptyList()
        else {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            (0 until arr.length()).map { HostProfile.fromJson(arr.getJSONObject(it)) }
        }
    } catch (e: Exception) {
        emptyList()
    }
}

/** 쓰다 말고 죽어도 파일이 깨지지 않게: 임시 파일에 쓰고 이름을 바꾼다. */
object AtomicFile {
    fun write(file: File, data: ByteArray) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.outputStream().use {
            it.write(data)
            it.fd.sync()
        }
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
