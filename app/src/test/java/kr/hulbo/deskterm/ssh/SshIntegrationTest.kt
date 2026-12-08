package kr.hulbo.deskterm.ssh

import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.UIKeyboardInteractive
import com.jcraft.jsch.UserInfo
import kr.hulbo.deskterm.data.HostKeyVerifier
import kr.hulbo.deskterm.data.KeyTools
import kr.hulbo.deskterm.data.KnownHostsStore
import org.apache.sshd.common.channel.PtyMode
import org.apache.sshd.common.config.keys.KeyUtils
import org.apache.sshd.server.Environment
import org.apache.sshd.server.ExitCallback
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.auth.password.PasswordAuthenticator
import org.apache.sshd.server.auth.pubkey.PublickeyAuthenticator
import org.apache.sshd.server.channel.ChannelSession
import org.apache.sshd.server.command.Command
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.apache.sshd.server.shell.ShellFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * 테스트 안에 진짜 SSH 서버(Apache MINA SSHD)를 띄워, 앱과 똑같은 JSch 설정으로
 * 접속 · 호스트 키 확인 · 비밀번호/키보드 대화형/공개키 인증 · PTY · 셸 입출력을 끝까지 확인한다.
 */
class SshIntegrationTest {

    private lateinit var server: SshServer
    private lateinit var knownFile: File
    private lateinit var store: KnownHostsStore
    private val generated = KeyTools.generate(KeyTools.TYPE_ED25519, "it@deskterm")
    private val lastTerm = arrayOfNulls<String>(1)
    private val lastCols = AtomicInteger()
    @Volatile private var lastModes: Map<PtyMode, Int> = emptyMap()

    @Before fun setUp() {
        server = SshServer.setUpDefaultServer()
        server.host = "127.0.0.1"
        server.port = 0
        server.keyPairProvider = SimpleGeneratorHostKeyProvider()
        server.passwordAuthenticator = PasswordAuthenticator { user, pw, _ -> user == "tester" && pw == "비밀번호123" }
        server.publickeyAuthenticator = PublickeyAuthenticator { user, key, _ ->
            user == "keyuser" && KeyUtils.getFingerPrint(key) == generated.parsed.fingerprint
        }
        server.shellFactory = ShellFactory { EchoShell() }
        server.start()
        knownFile = Files.createTempFile("known", ".txt").toFile()
        store = KnownHostsStore(knownFile)
    }

    @After fun tearDown() {
        server.stop(true)
        knownFile.delete()
    }

    /** 앱([SshSession.runConnection])과 같은 설정으로 세션을 만든다. */
    private fun session(user: String, ui: UserInfo, identity: ByteArray? = null): Session {
        val jsch = JSch()
        jsch.hostKeyRepository = HostKeyVerifier(store)
        if (identity != null) jsch.addIdentity("k", identity, null, null)
        val s = jsch.getSession(user, "127.0.0.1", server.port)
        s.userInfo = ui
        s.setConfig("StrictHostKeyChecking", "ask")
        s.setConfig("PreferredAuthentications", "publickey,keyboard-interactive,password")
        return s
    }

    private open class TestUi(private val pw: String?) : UserInfo, UIKeyboardInteractive {
        var yesNoAsked = 0
        var passwordAsked = 0
        override fun getPassphrase(): String? = null
        override fun getPassword(): String? = pw
        override fun promptPassword(message: String?): Boolean { passwordAsked++; return pw != null }
        override fun promptPassphrase(message: String?) = false
        override fun promptYesNo(message: String?): Boolean { yesNoAsked++; return true }
        override fun showMessage(message: String?) {}
        override fun promptKeyboardInteractive(
            destination: String?, name: String?, instruction: String?, prompt: Array<out String>, echo: BooleanArray,
        ): Array<String>? = if (pw == null) null else Array(prompt.size) { pw }
    }

    private fun shellRoundTrip(s: Session) {
        val ch = s.openChannel("shell") as ChannelShell
        ch.setPtyType("xterm-256color", 120, 40, 0, 0)
        ch.setTerminalMode(TerminalModes.encode(utf8 = true))
        val input = ch.inputStream
        val out = ch.outputStream
        ch.connect(5000)
        out.write("안녕 hello\r".toByteArray(Charsets.UTF_8))
        out.flush()
        val got = readUntil(input, "안녕 hello")
        assertTrue(got, got.contains("TERM=xterm-256color"))
        assertTrue(got, got.contains("안녕 hello"))
        assertEquals("xterm-256color", lastTerm[0])
        assertEquals(120, lastCols.get())
        assertEquals("터미널 모드: ICRNL", 1, lastModes[PtyMode.ICRNL])
        assertEquals("터미널 모드: IUTF8", 1, lastModes[PtyMode.IUTF8])
        assertEquals("터미널 모드: VERASE", 127, lastModes[PtyMode.VERASE])
        out.write("q".toByteArray()); out.flush()
        val deadline = System.currentTimeMillis() + 5000
        while (!ch.isClosed && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertTrue(ch.isClosed)
        assertEquals(0, ch.exitStatus)
        ch.disconnect()
    }

    private fun readUntil(input: InputStream, marker: String, timeoutMs: Long = 5000): String {
        val acc = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (input.available() > 0) {
                val n = input.read(buf)
                if (n < 0) break
                acc.write(buf, 0, n)
                if (acc.toString(Charsets.UTF_8.name()).contains(marker)) break
            } else Thread.sleep(10)
        }
        return acc.toString(Charsets.UTF_8.name())
    }

    @Test fun passwordLoginAsksHostKeyOnlyOnce() {
        val ui = TestUi("비밀번호123")
        val s = session("tester", ui)
        s.connect(5000)
        assertEquals("처음 보는 서버는 한 번 묻는다", 1, ui.yesNoAsked)
        assertEquals(1, store.all().size)
        shellRoundTrip(s)
        s.disconnect()

        val ui2 = TestUi("비밀번호123")
        val s2 = session("tester", ui2)
        s2.connect(5000)
        assertEquals("저장된 키면 다시 묻지 않는다", 0, ui2.yesNoAsked)
        assertNull(s2.hostKeyRepository.let { (it as HostKeyVerifier).pending })
        s2.disconnect()
    }

    @Test fun wrongPasswordFails() {
        val s = session("tester", TestUi("틀림"))
        try {
            s.connect(5000)
            fail("인증이 실패해야 한다")
        } catch (e: JSchException) {
            assertTrue(e.message, e.message!!.contains("Auth fail") || e.message!!.contains("Auth cancel"))
        }
    }

    @Test fun changedHostKeyIsDetected() {
        // 한 번 접속해 진짜 키를 저장한 다음, 같은 종류의 다른 키로 바꿔치기한다.
        session("tester", TestUi("비밀번호123")).apply { connect(5000); disconnect() }
        val real = store.all().single()
        val bytes = java.util.Base64.getDecoder().decode(real.key)
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 0x55).toByte()
        store.add(real.host, real.type, java.util.Base64.getEncoder().encodeToString(bytes))

        // 저장된 키와 다르면 CHANGED 로 판단하고, 사용자가 거절하면 접속하지 않는다.
        val verifier = HostKeyVerifier(store)
        val jsch = JSch()
        jsch.hostKeyRepository = verifier
        val s = jsch.getSession("tester", "127.0.0.1", server.port)
        val ui = object : TestUi("비밀번호123") {
            override fun promptYesNo(message: String?): Boolean { super.promptYesNo(message); return false }
        }
        s.userInfo = ui
        s.setConfig("StrictHostKeyChecking", "ask")
        try {
            s.connect(5000)
            fail("바뀐 키를 거절했으므로 실패해야 한다")
        } catch (e: JSchException) {
            val p = verifier.pending
            assertNotNull(p)
            assertTrue("바뀐 키로 판단해야 한다: ${p!!.type}", p.changed)
        }
    }

    @Test fun ed25519PublicKeyLogin() {
        val ui = TestUi(null)
        val s = session("keyuser", ui, generated.privateKey)
        s.connect(5000)
        assertEquals("키 인증이면 비밀번호를 묻지 않는다", 0, ui.passwordAsked)
        shellRoundTrip(s)
        s.disconnect()
    }

    /** 받은 바이트를 그대로 돌려주는 셸. 'q' 를 받으면 종료 코드 0 으로 끝난다. */
    private inner class EchoShell : Command {
        private lateinit var input: InputStream
        private lateinit var out: OutputStream
        private var exit: ExitCallback? = null
        @Volatile private var running = true

        override fun setInputStream(i: InputStream) { input = i }
        override fun setOutputStream(o: OutputStream) { out = o }
        override fun setErrorStream(e: OutputStream) {}
        override fun setExitCallback(c: ExitCallback) { exit = c }

        override fun start(channel: ChannelSession, env: Environment) {
            lastTerm[0] = env.env[Environment.ENV_TERM]
            lastCols.set(env.env[Environment.ENV_COLUMNS]?.toIntOrNull() ?: -1)
            lastModes = HashMap(env.ptyModes)
            thread(isDaemon = true) {
                try {
                    out.write("TERM=${lastTerm[0]}\r\n".toByteArray()); out.flush()
                    val buf = ByteArray(1024)
                    while (running) {
                        val n = input.read(buf)
                        if (n < 0) break
                        if (buf.take(n).contains('q'.code.toByte())) break
                        out.write(buf, 0, n); out.flush()
                    }
                } catch (_: Exception) {
                }
                exit?.onExit(0)
            }
        }

        override fun destroy(channel: ChannelSession) { running = false }
    }
}
