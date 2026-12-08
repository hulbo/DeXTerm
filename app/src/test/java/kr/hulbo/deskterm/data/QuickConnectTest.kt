package kr.hulbo.deskterm.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickConnectTest {

    private fun t(user: String, host: String, port: Int = 22) = QuickConnect.Target(user, host, port)

    @Test fun hostOnly() = assertEquals(t("", "example.com"), QuickConnect.parse("example.com"))
    @Test fun hostPort() = assertEquals(t("", "10.0.0.5", 2222), QuickConnect.parse(" 10.0.0.5:2222 "))
    @Test fun userHost() = assertEquals(t("root", "srv"), QuickConnect.parse("root@srv"))
    @Test fun userHostPort() = assertEquals(t("dev", "srv.local", 2200), QuickConnect.parse("dev@srv.local:2200"))
    @Test fun sshUrl() = assertEquals(t("me", "h", 2022), QuickConnect.parse("ssh://me@h:2022/"))
    @Test fun ipv6Bracket() = assertEquals(t("u", "fe80::1", 2222), QuickConnect.parse("u@[fe80::1]:2222"))
    @Test fun ipv6Bare() = assertEquals(t("", "fe80::1"), QuickConnect.parse("fe80::1"))
    @Test fun userWithAt() = assertEquals(t("a@corp", "h"), QuickConnect.parse("a@corp@h"))

    @Test fun sshCommandPortFirst() = assertEquals(t("pi", "raspberrypi", 2222), QuickConnect.parse("ssh -p 2222 pi@raspberrypi"))
    @Test fun sshCommandPortLast() = assertEquals(t("pi", "raspberrypi", 2222), QuickConnect.parse("ssh pi@raspberrypi -p 2222"))
    @Test fun sshCommandLoginOption() = assertEquals(t("admin", "nas"), QuickConnect.parse("ssh -l admin nas"))
    @Test fun sshCommandSkipsValueOptions() =
        assertEquals(t("u", "h", 2200), QuickConnect.parse("ssh -i ~/.ssh/id_ed25519 -o StrictHostKeyChecking=no -p2200 u@h"))

    @Test fun invalid() {
        assertNull(QuickConnect.parse(""))
        assertNull(QuickConnect.parse("   "))
        assertNull(QuickConnect.parse("host:abc"))
        assertNull(QuickConnect.parse("host:70000"))
        assertNull(QuickConnect.parse("user@"))
        assertNull(QuickConnect.parse("ssh -p"))
    }
}
