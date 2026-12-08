package kr.hulbo.deskterm.data

import org.json.JSONObject
import java.util.UUID

/** 저장된 접속 정보 하나 — PuTTY 의 "Saved Session" 에 해당한다. */
data class HostProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val host: String = "",
    val port: Int = 22,
    val username: String = "",
    /** 공개키 인증에 쓸 키([KeyRepository] 의 id). 없으면 비밀번호/키보드 대화형 인증. */
    val keyId: String? = null,
    /** 기기 키스토어로 암호화한 비밀번호. 없으면 접속할 때 터미널에서 묻는다. */
    val encryptedPassword: String? = null,
    val charset: String = "UTF-8",
    val termType: String = "xterm-256color",
    val keepAliveSec: Int = 30,
    /** 접속 직후 셸에 보낼 명령(예: `tmux attach || tmux`). */
    val startupCommand: String = "",
    /** 포트 포워딩. 한 줄에 하나: `L 8080:localhost:80` 또는 `R 9000:localhost:9000`. */
    val portForwards: String = "",
    val compression: Boolean = false,
    val lastUsed: Long = 0,
) {
    val displayName: String
        get() = name.ifBlank { address }

    val address: String
        get() = buildString {
            if (username.isNotBlank()) append(username).append('@')
            append(host)
            if (port != 22) append(':').append(port)
        }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("host", host)
        put("port", port)
        put("username", username)
        put("keyId", keyId ?: JSONObject.NULL)
        put("encryptedPassword", encryptedPassword ?: JSONObject.NULL)
        put("charset", charset)
        put("termType", termType)
        put("keepAliveSec", keepAliveSec)
        put("startupCommand", startupCommand)
        put("portForwards", portForwards)
        put("compression", compression)
        put("lastUsed", lastUsed)
    }

    companion object {
        fun fromJson(o: JSONObject) = HostProfile(
            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
            name = o.optString("name"),
            host = o.optString("host"),
            port = o.optInt("port", 22),
            username = o.optString("username"),
            keyId = o.optStringOrNull("keyId"),
            encryptedPassword = o.optStringOrNull("encryptedPassword"),
            charset = o.optString("charset", "UTF-8").ifBlank { "UTF-8" },
            termType = o.optString("termType", "xterm-256color").ifBlank { "xterm-256color" },
            keepAliveSec = o.optInt("keepAliveSec", 30),
            startupCommand = o.optString("startupCommand"),
            portForwards = o.optString("portForwards"),
            compression = o.optBoolean("compression", false),
            lastUsed = o.optLong("lastUsed", 0),
        )

        private fun JSONObject.optStringOrNull(key: String): String? =
            if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }
    }
}
