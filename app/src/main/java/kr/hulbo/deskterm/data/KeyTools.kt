package kr.hulbo.deskterm.data

import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Base64

/**
 * SSH 키 다루기(생성·읽기·지문) — 안드로이드 API 를 쓰지 않으므로 JVM 테스트로 검증한다.
 * OpenSSH(신형/PEM)·PuTTY(.ppk v2/v3) 개인키를 모두 읽는다.
 */
object KeyTools {

    class Parsed(
        val type: String,
        val publicKey: String,
        val fingerprint: String,
        val wasEncrypted: Boolean,
    )

    sealed class ParseResult {
        class Ok(val key: Parsed) : ParseResult()
        object NeedPassphrase : ParseResult()
        object WrongPassphrase : ParseResult()
        class Error(val message: String) : ParseResult()
    }

    class Generated(val privateKey: ByteArray, val parsed: Parsed)

    const val TYPE_ED25519 = "ed25519"
    const val TYPE_RSA = "rsa"
    const val TYPE_ECDSA = "ecdsa"

    fun generate(type: String, comment: String, bits: Int = 3072): Generated {
        val jsch = JSch()
        val kp = when (type) {
            TYPE_RSA -> KeyPair.genKeyPair(jsch, KeyPair.RSA, bits)
            TYPE_ECDSA -> KeyPair.genKeyPair(jsch, KeyPair.ECDSA, 256)
            else -> KeyPair.genKeyPair(jsch, KeyPair.ED25519)
        }
        try {
            kp.publicKeyComment = comment
            val prv = ByteArrayOutputStream().also { kp.writeOpenSSHv1PrivateKey(it, null, comment) }.toByteArray()
            return Generated(prv, describe(kp, comment, wasEncrypted = false))
        } finally {
            kp.dispose()
        }
    }

    fun parse(content: ByteArray, passphrase: String?, comment: String): ParseResult {
        val kp = try {
            KeyPair.load(JSch(), content, null)
        } catch (e: Exception) {
            return ParseResult.Error("개인키 형식을 알 수 없습니다: ${e.message ?: e.javaClass.simpleName}")
        }
        try {
            if (kp.keyType == KeyPair.ERROR || kp.keyType == KeyPair.UNKNOWN) {
                return ParseResult.Error("지원하지 않는 키 형식입니다.")
            }
            val wasEncrypted = kp.isEncrypted
            if (wasEncrypted) {
                if (passphrase.isNullOrEmpty()) return ParseResult.NeedPassphrase
                if (!kp.decrypt(passphrase.toByteArray(Charsets.UTF_8))) return ParseResult.WrongPassphrase
            }
            return ParseResult.Ok(describe(kp, comment, wasEncrypted))
        } catch (e: Exception) {
            return ParseResult.Error(e.message ?: e.javaClass.simpleName)
        } finally {
            kp.dispose()
        }
    }

    private fun describe(kp: KeyPair, comment: String, wasEncrypted: Boolean): Parsed {
        val blob = kp.publicKeyBlob ?: throw IllegalStateException("공개키를 꺼낼 수 없습니다.")
        val type = blobType(blob)
        val pub = "$type ${Base64.getEncoder().encodeToString(blob)} $comment".trim()
        return Parsed(type, pub, fingerprint(blob), wasEncrypted)
    }

    /** OpenSSH 와 같은 SHA256 지문 (`SHA256:...`). */
    fun fingerprint(blob: ByteArray): String {
        val d = MessageDigest.getInstance("SHA-256").digest(blob)
        return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(d)
    }

    /** 공개키 블롭 맨 앞의 알고리즘 이름(`ssh-ed25519` 등). */
    fun blobType(blob: ByteArray): String {
        if (blob.size < 4) return "unknown"
        val len = ((blob[0].toInt() and 0xFF) shl 24) or ((blob[1].toInt() and 0xFF) shl 16) or
            ((blob[2].toInt() and 0xFF) shl 8) or (blob[3].toInt() and 0xFF)
        if (len <= 0 || 4 + len > blob.size) return "unknown"
        return String(blob, 4, len, Charsets.US_ASCII)
    }
}
