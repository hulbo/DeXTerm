package kr.hulbo.deskterm.data

/**
 * 빠른 접속 입력란 해석기 — PuTTY 의 "Host Name" 칸처럼 한 줄로 접속한다.
 *
 * 받아들이는 형식:
 * - `host`, `host:2222`, `user@host`, `user@host:2222`
 * - `ssh://user@host:2222`
 * - `[fe80::1]:2222` (IPv6)
 * - `ssh -p 2222 user@host` / `ssh user@host -p 2222` / `ssh -l user host` (다른 곳에서 복사한 명령 그대로)
 */
object QuickConnect {

    data class Target(val user: String, val host: String, val port: Int)

    fun parse(input: String): Target? {
        val tokens = input.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
        if (tokens.isEmpty()) return null
        if (tokens[0] == "ssh") tokens.removeAt(0)

        var port: Int? = null
        var user: String? = null
        var target: String? = null
        var i = 0
        while (i < tokens.size) {
            val t = tokens[i]
            when {
                t == "-p" && i + 1 < tokens.size -> { port = tokens[i + 1].toIntOrNull() ?: return null; i++ }
                t.startsWith("-p") && t.length > 2 -> port = t.substring(2).toIntOrNull() ?: return null
                t == "-l" && i + 1 < tokens.size -> { user = tokens[i + 1]; i++ }
                t.startsWith("-") -> {
                    // 값을 받는 다른 ssh 옵션(-i, -o 등)은 값까지 건너뛴다.
                    if (t.length == 2 && t[1] in "bcDEeFIiJLmOoQRSWw" && i + 1 < tokens.size) i++
                }
                target == null -> target = t
            }
            i++
        }
        var rest = target?.removePrefix("ssh://")?.trimEnd('/') ?: return null

        val at = rest.lastIndexOf('@')
        if (at >= 0) {
            user = rest.substring(0, at)
            rest = rest.substring(at + 1)
        }

        val host: String
        if (rest.startsWith("[")) {
            val close = rest.indexOf(']')
            if (close < 0) return null
            host = rest.substring(1, close)
            val after = rest.substring(close + 1)
            if (after.startsWith(":")) port = after.substring(1).toIntOrNull() ?: return null
        } else if (rest.count { it == ':' } == 1) {
            val c = rest.indexOf(':')
            host = rest.substring(0, c)
            port = rest.substring(c + 1).toIntOrNull() ?: return null
        } else {
            host = rest
        }
        if (host.isBlank()) return null
        val p = port ?: 22
        if (p !in 1..65535) return null
        return Target(user.orEmpty(), host, p)
    }
}
