package kr.hulbo.deskterm.ssh

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Handler
import android.os.Looper
import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchChangedHostKeyException
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.UIKeyboardInteractive
import com.jcraft.jsch.UserInfo
import kr.hulbo.deskterm.App
import kr.hulbo.deskterm.data.HostKeyVerifier
import kr.hulbo.deskterm.data.HostProfile
import kr.hulbo.deskterm.data.KeyEntry
import kr.hulbo.deskterm.data.SecretBox
import kr.hulbo.deskterm.terminal.TerminalEmulator
import kr.hulbo.deskterm.terminal.WcWidth
import java.io.IOException
import java.io.OutputStream
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.charset.Charset
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * SSH 접속 하나 = 터미널 탭 하나.
 *
 * 스레드 구성:
 * - 접속 스레드: JSch 연결·인증 후 서버 출력을 읽어 큐에 넣는다.
 * - 메인 스레드: 큐를 비우며 [emulator] 를 갱신하고 화면에 알린다(에뮬레이터는 메인 스레드 전용).
 * - 쓰기 스레드: 키 입력을 서버로 보낸다(네트워크 I/O 는 메인 스레드에서 할 수 없다).
 *
 * 아이디·비밀번호·호스트 키 확인은 PuTTY 처럼 터미널 안에서 묻는다([ask]).
 */
class SshSession internal constructor(val id: Int, profile: HostProfile) : TerminalEmulator.Client {

    enum class State { CONNECTING, CONNECTED, DISCONNECTED }

    interface Listener {
        fun onScreenChanged(session: SshSession) {}
        fun onTitleChanged(session: SshSession) {}
        fun onStateChanged(session: SshSession) {}
        fun onBell(session: SshSession) {}
        /** 터미널 안에서 입력(아이디/비밀번호 등)을 기다리기 시작했다 — 키보드를 띄울 때다. */
        fun onPrompt(session: SshSession) {}
        fun onRemoteClipboard(session: SshSession, text: String) {}
    }

    var profile: HostProfile = profile
        private set

    val emulator = TerminalEmulator(80, 24, App.settings.scrollback, this)

    @Volatile
    var state: State = State.CONNECTING
        private set

    val title: String
        get() = emulator.title.ifBlank { profile.displayName }

    /** 사용자가 탭을 닫았다. */
    @Volatile
    var closed = false
        private set

    private val listeners = CopyOnWriteArraySet<Listener>()
    private val main = Handler(Looper.getMainLooper())
    private val writer: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "ssh-io-$id").apply { isDaemon = true }
    }

    @Volatile private var jschSession: Session? = null
    @Volatile private var channel: ChannelShell? = null
    @Volatile private var output: OutputStream? = null
    @Volatile private var generation = 0

    @Volatile private var ptyCols = 80
    @Volatile private var ptyRows = 24
    @Volatile private var ptyW = 0
    @Volatile private var ptyH = 0

    private var charset: Charset = Charsets.UTF_8
    private var decoder = TextDecoder(charset)
    private val sink = CodePointSink { emulator.process(it) }

    // 서버 출력 큐 (접속 스레드 → 메인 스레드)
    private val inLock = Object()
    private var inBuf = ByteArray(64 * 1024)
    private var inLen = 0
    private var drainPosted = false

    private class LocalPrompt(val echo: Boolean, val singleKey: Boolean, val result: CompletableFuture<String?>) {
        val buf = StringBuilder()
    }
    private var prompt: LocalPrompt? = null

    val isPrompting: Boolean get() = prompt != null

    fun addListener(l: Listener) { listeners.add(l) }
    fun removeListener(l: Listener) { listeners.remove(l) }

    // ════════════════════════════════════════════════════════════════════
    //  접속
    // ════════════════════════════════════════════════════════════════════

    /** 접속을 시작한다(메인 스레드). 이미 연결 중이면 아무것도 하지 않는다. */
    fun connect() {
        if (closed || generation > 0) return
        connectFresh()
    }

    /** 끊긴 세션을 다시 연결한다. */
    fun reconnect() {
        if (closed || state != State.DISCONNECTED) return
        emulator.resetModes()
        printLocal("\r\n")
        connectFresh()
    }

    private fun connectFresh() {
        val gen = ++generation
        charset = resolveCharset(profile.charset)
        decoder = TextDecoder(charset)
        state = State.CONNECTING
        notifyState()
        thread(name = "ssh-conn-$id", isDaemon = true) { runConnection(gen) }
    }

    private class Cancelled : Exception()

    private fun runConnection(gen: Int) {
        var reason: String? = null
        var sess: Session? = null
        var ch: ChannelShell? = null
        try {
            val p = profile
            postLocal("\u001b[2m${p.host}:${p.port} 에 접속하는 중...\u001b[0m\r\n")

            var user = p.username.trim()
            if (user.isEmpty()) {
                user = ask("login as: ", echo = true)?.trim().orEmpty()
                if (user.isEmpty()) throw Cancelled()
            }

            val jsch = JSch()
            val verifier = HostKeyVerifier(App.knownHosts)
            jsch.hostKeyRepository = verifier

            val key = App.keys.get(p.keyId)
            if (key != null) {
                val prv = App.keys.privateKey(key.id) ?: throw IOException("저장된 개인키를 읽을 수 없습니다.")
                val pass = App.keys.passphrase(key)
                jsch.addIdentity(key.name, prv, null, pass?.toByteArray(Charsets.UTF_8))
            }

            sess = jsch.getSession(user, p.host, p.port)
            sess.userInfo = Prompter(user, p, key, verifier)
            sess.setConfig("StrictHostKeyChecking", "ask")
            // GSSAPI(Kerberos)는 안드로이드에 없는 클래스를 쓰므로 뺀다.
            sess.setConfig("PreferredAuthentications", "publickey,keyboard-interactive,password")
            if (p.compression) {
                sess.setConfig("compression.s2c", "zlib@openssh.com,zlib,none")
                sess.setConfig("compression.c2s", "zlib@openssh.com,zlib,none")
            }
            if (p.keepAliveSec > 0) {
                sess.setServerAliveInterval(p.keepAliveSec * 1000)
                sess.serverAliveCountMax = 4
            }
            jschSession = sess
            sess.connect(CONNECT_TIMEOUT_MS)
            if (closed || gen != generation) throw Cancelled()

            applyForwards(sess, p.portForwards)

            ch = sess.openChannel("shell") as ChannelShell
            ch.setPtyType(p.termType.ifBlank { "xterm-256color" }, ptyCols, ptyRows, ptyW, ptyH)
            ch.setTerminalMode(TerminalModes.encode(charset == Charsets.UTF_8))
            // PTY 를 주지 않는 서버는 프롬프트·오류를 stderr 로 보낸다. 화면에 함께 찍는다.
            ch.setExtOutputStream(object : OutputStream() {
                override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
                override fun write(b: ByteArray, off: Int, len: Int) {
                    if (len > 0 && gen == generation) enqueue(b, off, len)
                }
            }, true)
            val input = ch.inputStream
            val out = ch.outputStream
            ch.connect(CONNECT_TIMEOUT_MS)
            channel = ch
            output = out
            App.hosts.touch(p.id)

            main.post {
                if (gen != generation || closed) return@post
                state = State.CONNECTED
                notifyState()
                if (p.startupCommand.isNotBlank()) sendRaw(encode(p.startupCommand.trimEnd() + "\r"))
            }

            val buf = ByteArray(32 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (n > 0 && gen == generation) enqueue(buf, 0, n)
            }
            val status = ch.exitStatus
            if (status > 0) reason = "종료 코드 $status"
        } catch (e: Cancelled) {
            reason = "취소됨"
        } catch (e: Throwable) {
            reason = if (closed) null else describe(e)
        } finally {
            output = null
            val c = ch
            val s = sess
            runCatching { c?.disconnect() }
            runCatching { s?.disconnect() }
            if (gen == generation) {
                channel = null
                jschSession = null
            }
            main.post {
                if (gen != generation) return@post
                cancelPrompt()
                state = State.DISCONNECTED
                if (!closed) {
                    printLocal(
                        "\r\n\u001b[0m\u001b[33m[연결 종료" + (reason?.let { ": $it" } ?: "") +
                            "]  Enter 키를 누르면 다시 연결합니다.\u001b[0m\r\n",
                    )
                }
                notifyState()
            }
        }
    }

    private fun applyForwards(sess: Session, spec: String) {
        for (raw in spec.lines()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val body = line.removePrefix("-")
            val kind = body.first().uppercaseChar()
            val conf = body.substring(1).trim().replace(Regex("\\s+"), ":")
            try {
                when (kind) {
                    'L' -> {
                        sess.setPortForwardingL(conf)
                        postLocal("\u001b[2m[터널] 로컬 포워딩 $conf\u001b[0m\r\n")
                    }
                    'R' -> {
                        sess.setPortForwardingR(conf)
                        postLocal("\u001b[2m[터널] 원격 포워딩 $conf\u001b[0m\r\n")
                    }
                    else -> postLocal("\u001b[33m[터널] 지원하지 않는 형식(L 또는 R 만 가능): $line\u001b[0m\r\n")
                }
            } catch (e: Exception) {
                postLocal("\u001b[31m[터널 실패] $line — ${e.message}\u001b[0m\r\n")
            }
        }
    }

    /** JSch 가 인증 과정에서 부르는 질문들 — 모두 터미널 안에서 묻는다. */
    private inner class Prompter(
        private val user: String,
        private val p: HostProfile,
        private val key: KeyEntry?,
        private val verifier: HostKeyVerifier,
    ) : UserInfo, UIKeyboardInteractive {
        private var password: String? = null
        private var passphrase: String? = null
        private val saved: String? = SecretBox.decryptString(p.encryptedPassword)
        private var savedUsed = false
        private var typed = 0

        override fun getPassword(): String? = password
        override fun getPassphrase(): String? = passphrase

        override fun promptPassword(message: String?): Boolean {
            if (!savedUsed && saved != null) {
                savedUsed = true
                password = saved
                return true
            }
            if (typed > 0 || savedUsed) postLocal("\u001b[31m접근이 거부되었습니다.\u001b[0m\r\n")
            if (typed >= 3) return false
            typed++
            password = ask("$user@${p.host}'s password: ", echo = false)
            return password != null
        }

        override fun promptPassphrase(message: String?): Boolean {
            passphrase = ask("키 \"${key?.name ?: ""}\" 의 암호(passphrase): ", echo = false)
            return passphrase != null
        }

        override fun promptYesNo(message: String?): Boolean {
            val pend = verifier.pending
            val text = StringBuilder()
            if (pend != null) {
                if (pend.changed) {
                    text.append("\u001b[1;31m경고: 서버의 호스트 키가 저장된 것과 다릅니다!\u001b[0m\r\n")
                    text.append("누군가 중간에서 통신을 가로채고 있을 수 있습니다(중간자 공격).\r\n")
                    text.append("서버를 재설치한 것이 확실할 때만 새 키를 받아들이세요.\r\n")
                } else {
                    text.append("\u001b[33m처음 접속하는 서버입니다. 호스트 키를 확인하세요.\u001b[0m\r\n")
                }
                text.append("  서버   : ${pend.host}\r\n")
                text.append("  키 종류: ${pend.type}\r\n")
                text.append("  지문   : ${pend.fingerprint}\r\n")
                text.append("이 키를 신뢰하고 저장할까요? (y/n) ")
            } else {
                text.append((message ?: "").replace("\n", "\r\n")).append(" (y/n) ")
            }
            val ans = ask(text.toString(), echo = true, singleKey = true) ?: return false
            return ans == "y" || ans == "Y" || ans == "ㅛ"
        }

        override fun showMessage(message: String?) {
            if (!message.isNullOrEmpty()) postLocal(message.replace("\r\n", "\n").replace("\n", "\r\n") + "\r\n")
        }

        override fun promptKeyboardInteractive(
            destination: String?,
            name: String?,
            instruction: String?,
            prompt: Array<String>?,
            echo: BooleanArray?,
        ): Array<String>? {
            if (prompt == null) return null
            if (!name.isNullOrBlank()) postLocal(name + "\r\n")
            if (!instruction.isNullOrBlank()) postLocal(instruction.replace("\n", "\r\n") + "\r\n")
            if (prompt.isEmpty()) return emptyArray()
            if (prompt.size == 1 && echo?.getOrNull(0) != true && !savedUsed && saved != null) {
                savedUsed = true
                return arrayOf(saved)
            }
            if (savedUsed || typed > 0) postLocal("\u001b[31m접근이 거부되었습니다.\u001b[0m\r\n")
            if (typed >= 3) return null
            typed++
            return Array(prompt.size) { i ->
                ask(prompt[i], echo = echo?.getOrNull(i) ?: false) ?: return null
            }
        }
    }

    private fun describe(e: Throwable): String {
        val chain = generateSequence(e) { it.cause }.toList()
        val root = chain.last()
        val msg = e.message.orEmpty()
        return when {
            chain.any { it is UnknownHostException } -> "호스트를 찾을 수 없습니다 (${root.message})"
            chain.any { it is ConnectException } -> "연결이 거부되었습니다 — 주소와 포트를 확인하세요"
            chain.any { it is NoRouteToHostException } -> "호스트에 도달할 수 없습니다 — 네트워크를 확인하세요"
            chain.any { it is SocketTimeoutException } || msg.contains("timeout", true) -> "연결 시간이 초과되었습니다"
            e is JSchChangedHostKeyException -> "호스트 키가 바뀌어 접속을 중단했습니다"
            msg.contains("reject HostKey", true) || msg.contains("UnknownHostKey", true) -> "호스트 키를 거부했습니다"
            msg.contains("Auth cancel", true) -> "인증을 취소했습니다"
            msg.contains("Auth fail", true) -> "인증에 실패했습니다"
            e is JSchException -> msg.ifBlank { e.javaClass.simpleName }
            else -> (root.message ?: e.message ?: root.javaClass.simpleName)
        }
    }

    // ════════════════════════════════════════════════════════════════════
    //  서버 출력 → 에뮬레이터
    // ════════════════════════════════════════════════════════════════════

    private fun enqueue(b: ByteArray, off: Int, n: Int) {
        synchronized(inLock) {
            // 화면 처리가 못 따라오면 잠시 기다린다(메모리가 무한정 늘지 않게).
            while (inLen > MAX_PENDING && !closed) (inLock as Object).wait(200)
            if (inLen + n > inBuf.size) inBuf = inBuf.copyOf(maxOf(inBuf.size * 2, inLen + n))
            System.arraycopy(b, off, inBuf, inLen, n)
            inLen += n
            if (!drainPosted) {
                drainPosted = true
                main.post(drain)
            }
        }
    }

    private val drain: Runnable = Runnable {
        val chunk: ByteArray
        synchronized(inLock) {
            val take = minOf(inLen, DRAIN_CHUNK)
            chunk = inBuf.copyOfRange(0, take)
            System.arraycopy(inBuf, take, inBuf, 0, inLen - take)
            inLen -= take
            if (inLen > 0) main.post(drainAgain) else drainPosted = false
            (inLock as Object).notifyAll()
        }
        decoder.decode(chunk, 0, chunk.size, sink)
        notifyScreen()
    }
    private val drainAgain: Runnable = Runnable { drain.run() }

    /** 로컬 메시지를 화면에 찍는다(메인 스레드). */
    fun printLocal(text: String) {
        emulator.process(text)
        notifyScreen()
    }

    private fun postLocal(text: String) = main.post { if (!closed) printLocal(text) }

    // ════════════════════════════════════════════════════════════════════
    //  입력 → 서버
    // ════════════════════════════════════════════════════════════════════

    /** 키보드·붙여넣기 입력(메인 스레드). */
    fun write(text: String) {
        if (text.isEmpty() || closed) return
        prompt?.let { promptInput(it, text); return }
        when (state) {
            State.CONNECTED -> sendRaw(encode(text))
            State.DISCONNECTED -> if (text.contains('\r') || text.contains('\n')) reconnect()
            State.CONNECTING -> Unit
        }
    }

    private fun encode(text: String): ByteArray = text.toByteArray(charset)

    private fun sendRaw(data: ByteArray) {
        val out = output ?: return
        if (writer.isShutdown) return
        writer.execute {
            try {
                out.write(data)
                out.flush()
            } catch (_: IOException) {
            }
        }
    }

    override fun onResponse(data: ByteArray) {
        if (state == State.CONNECTED && prompt == null) sendRaw(data)
    }

    override fun onTitleChanged(title: String) {
        listeners.forEach { it.onTitleChanged(this) }
        SessionManager.changed()
    }

    override fun onBell() {
        listeners.forEach { it.onBell(this) }
    }

    override fun onClipboardWrite(text: String) {
        if (!App.settings.allowRemoteClipboard) return
        val cm = App.context.getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("terminal", text))
        listeners.forEach { it.onRemoteClipboard(this, text) }
    }

    /** 터미널 크기 변경(메인 스레드). 서버에도 알려서 vim·top 등이 다시 그리게 한다. */
    fun resize(cols: Int, rows: Int, widthPx: Int, heightPx: Int) {
        if (cols <= 0 || rows <= 0) return
        val changed = cols != emulator.cols || rows != emulator.rows
        ptyCols = cols
        ptyRows = rows
        ptyW = widthPx
        ptyH = heightPx
        if (!changed) return
        emulator.resize(cols, rows)
        val ch = channel
        if (ch != null && !writer.isShutdown) writer.execute { runCatching { ch.setPtySize(cols, rows, widthPx, heightPx) } }
        notifyScreen()
    }

    // ── 터미널 안 질문(PuTTY 의 "login as:" 방식) ──

    /** 접속 스레드에서 부른다. 사용자가 Enter 를 칠 때까지 기다린다. 취소하면 null. */
    private fun ask(message: String, echo: Boolean, singleKey: Boolean = false): String? {
        if (closed) return null
        val f = CompletableFuture<String?>()
        main.post {
            if (closed) {
                f.complete(null)
                return@post
            }
            printLocal(message)
            prompt = LocalPrompt(echo, singleKey, f)
            listeners.forEach { it.onPrompt(this) }
        }
        return try {
            f.get()
        } catch (e: Exception) {
            null
        }
    }

    private fun promptInput(p: LocalPrompt, text: String) {
        // 방향키 같은 이스케이프 시퀀스는 무시한다.
        if (text.length > 1 && text[0] == '\u001b') return
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val ch = if (cp > 0xFFFF) 'x' else cp.toChar()
            when {
                ch == '\r' || ch == '\n' -> {
                    finishPrompt(p.buf.toString(), newline = true)
                    return
                }
                ch == '\u007f' || ch == '\b' -> if (p.buf.isNotEmpty()) {
                    val cp = p.buf.codePointBefore(p.buf.length)
                    p.buf.setLength(p.buf.length - Character.charCount(cp))
                    if (p.echo) printLocal(if (WcWidth.width(cp) == 2) "\b\b  \b\b" else "\b \b")
                }
                ch == '\u0003' || ch == '\u0004' || ch == '\u001b' -> {
                    printLocal("^C\r\n")
                    finishPrompt(null, newline = false)
                    return
                }
                ch == '\u0015' -> {
                    if (p.echo) {
                        val w = p.buf.codePoints().map { maxOf(1, WcWidth.width(it)) }.sum()
                        printLocal("\b".repeat(w) + " ".repeat(w) + "\b".repeat(w))
                    }
                    p.buf.setLength(0)
                }
                ch >= ' ' -> {
                    val s = String(Character.toChars(cp))
                    if (p.singleKey) {
                        printLocal("$s\r\n")
                        finishPrompt(s, newline = false)
                        return
                    }
                    p.buf.append(s)
                    if (p.echo) printLocal(s)
                }
            }
            i += Character.charCount(cp)
        }
    }

    private fun finishPrompt(value: String?, newline: Boolean) {
        val p = prompt ?: return
        prompt = null
        if (newline) printLocal("\r\n")
        p.result.complete(value)
    }

    private fun cancelPrompt() {
        val p = prompt ?: return
        prompt = null
        p.result.complete(null)
    }

    // ════════════════════════════════════════════════════════════════════
    //  종료 / 알림
    // ════════════════════════════════════════════════════════════════════

    /** 세션을 완전히 닫는다(탭 닫기). */
    fun close() {
        if (closed) return
        closed = true
        generation++
        cancelPrompt()
        val s = jschSession
        val c = channel
        output = null
        channel = null
        jschSession = null
        if (!writer.isShutdown) {
            writer.execute {
                runCatching { c?.disconnect() }
                runCatching { s?.disconnect() }
            }
            writer.shutdown()
        }
        synchronized(inLock) { (inLock as Object).notifyAll() }
        state = State.DISCONNECTED
        notifyState()
        listeners.clear()
    }

    private fun notifyScreen() {
        listeners.forEach { it.onScreenChanged(this) }
    }

    private fun notifyState() {
        listeners.forEach { it.onStateChanged(this) }
        SessionManager.changed()
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val MAX_PENDING = 2 * 1024 * 1024
        private const val DRAIN_CHUNK = 64 * 1024

        fun resolveCharset(name: String): Charset =
            runCatching { Charset.forName(name) }.getOrDefault(Charsets.UTF_8)
    }
}
