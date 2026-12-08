package kr.hulbo.deskterm.data

import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.file.Files

class KeyToolsTest {

    private fun roundTrip(type: String, bits: Int, expectType: String) {
        val g = KeyTools.generate(type, "test@deskterm", bits)
        assertEquals(expectType, g.parsed.type)
        assertTrue(g.parsed.publicKey.startsWith("$expectType "))
        assertTrue(g.parsed.publicKey.endsWith(" test@deskterm"))
        assertTrue(g.parsed.fingerprint.startsWith("SHA256:"))
        assertTrue(String(g.privateKey).contains("BEGIN OPENSSH PRIVATE KEY"))

        val r = KeyTools.parse(g.privateKey, null, "again")
        assertTrue("$r", r is KeyTools.ParseResult.Ok)
        r as KeyTools.ParseResult.Ok
        assertEquals(g.parsed.fingerprint, r.key.fingerprint)
        assertFalse(r.key.wasEncrypted)
    }

    @Test fun ed25519() = roundTrip(KeyTools.TYPE_ED25519, 256, "ssh-ed25519")
    @Test fun rsa() = roundTrip(KeyTools.TYPE_RSA, 2048, "ssh-rsa")
    @Test fun ecdsa() = roundTrip(KeyTools.TYPE_ECDSA, 256, "ecdsa-sha2-nistp256")

    @Test fun encryptedKeyNeedsPassphrase() {
        val kp = KeyPair.genKeyPair(JSch(), KeyPair.ED25519)
        val pem = ByteArrayOutputStream().also { kp.writeOpenSSHv1PrivateKey(it, "s3cret".toByteArray()) }.toByteArray()
        assertTrue(KeyTools.parse(pem, null, "k") is KeyTools.ParseResult.NeedPassphrase)
        assertTrue(KeyTools.parse(pem, "wrong", "k") is KeyTools.ParseResult.WrongPassphrase)
        val ok = KeyTools.parse(pem, "s3cret", "k")
        assertTrue(ok is KeyTools.ParseResult.Ok)
        assertTrue((ok as KeyTools.ParseResult.Ok).key.wasEncrypted)
    }

    @Test fun legacyPemRsa() {
        val kp = KeyPair.genKeyPair(JSch(), KeyPair.RSA, 2048)
        val pem = ByteArrayOutputStream().also { kp.writePrivateKey(it) }.toByteArray()
        assertTrue(String(pem).contains("BEGIN RSA PRIVATE KEY"))
        val r = KeyTools.parse(pem, null, "k")
        assertTrue(r is KeyTools.ParseResult.Ok)
        assertEquals("ssh-rsa", (r as KeyTools.ParseResult.Ok).key.type)
    }

    @Test fun garbageIsError() {
        assertTrue(KeyTools.parse("hello world".toByteArray(), null, "k") is KeyTools.ParseResult.Error)
    }

    @Test fun knownHostsStore() {
        val f = Files.createTempFile("kh", ".txt").toFile()
        try {
            val s = KnownHostsStore(f)
            assertEquals(com.jcraft.jsch.HostKeyRepository.NOT_INCLUDED, s.check("h", "ssh-ed25519", "AAAA"))
            s.add("h", "ssh-ed25519", "AAAA")
            assertEquals(com.jcraft.jsch.HostKeyRepository.OK, s.check("h", "ssh-ed25519", "AAAA"))
            assertEquals(com.jcraft.jsch.HostKeyRepository.CHANGED, s.check("h", "ssh-ed25519", "BBBB"))
            // 다시 읽어도 그대로
            val s2 = KnownHostsStore(f)
            assertEquals(1, s2.all().size)
            s2.remove("h", null)
            assertEquals(0, KnownHostsStore(f).all().size)
        } finally {
            f.delete()
        }
    }
}
