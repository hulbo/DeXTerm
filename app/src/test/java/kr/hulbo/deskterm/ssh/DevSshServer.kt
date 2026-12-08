package kr.hulbo.deskterm.ssh

import org.apache.sshd.server.SshServer
import org.apache.sshd.server.auth.password.PasswordAuthenticator
import org.apache.sshd.server.auth.pubkey.PublickeyAuthenticator
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.apache.sshd.server.shell.ProcessShellFactory
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Paths

/**
 * 개발용 로컬 SSH 서버 — 에뮬레이터에서 앱을 손으로 시험할 때 쓴다(평소 테스트에서는 건너뜀).
 *
 * ```
 * $env:DESKTERM_DEV_SERVER="600"   # 켜 둘 시간(초)
 * ./gradlew :app:testDebugUnitTest --tests "*DevSshServer*"
 * ```
 * 에뮬레이터 앱에서 `dev@10.0.2.2:2222` (비밀번호 `dev`) 로 접속한다. 127.0.0.1 에만 열리므로 밖에서는 접속할 수 없다.
 * 셸은 Windows 면 Git Bash, 그 밖에는 /bin/bash 를 PTY 없이 띄운다(줄 편집·전체 화면 프로그램은 제한됨).
 */
class DevSshServer {

    @Test fun run() {
        val seconds = System.getenv("DESKTERM_DEV_SERVER")?.toLongOrNull()
        assumeTrue("DESKTERM_DEV_SERVER 가 없으면 건너뜀", seconds != null && seconds > 0)

        val gitBash = File("C:\\Program Files\\Git\\bin\\bash.exe")
        val shell = System.getenv("DESKTERM_DEV_SHELL")
            ?: if (gitBash.exists()) gitBash.path else "/bin/bash"

        val server = SshServer.setUpDefaultServer()
        server.host = "127.0.0.1"
        server.port = System.getenv("DESKTERM_DEV_PORT")?.toIntOrNull() ?: 2222
        server.keyPairProvider = SimpleGeneratorHostKeyProvider(
            Paths.get(System.getProperty("java.io.tmpdir"), "deskterm-dev-hostkey.ser"),
        )
        server.passwordAuthenticator = PasswordAuthenticator { user, pw, _ -> user == "dev" && pw == "dev" }
        server.publickeyAuthenticator = PublickeyAuthenticator { user, _, _ -> user == "dev" }
        server.shellFactory = ProcessShellFactory(shell, "--login", "-i")
        server.start()
        println("DevSshServer: 127.0.0.1:${server.port} (dev/dev), shell=$shell, ${seconds}s")
        Thread.sleep(seconds!! * 1000)
        server.stop(true)
    }
}
