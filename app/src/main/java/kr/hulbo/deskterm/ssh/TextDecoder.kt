package kr.hulbo.deskterm.ssh

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * 네트워크에서 조각조각 들어오는 바이트를 코드포인트로 바꾼다.
 * 멀티바이트 문자가 패킷 경계에서 잘려도 다음 조각과 이어서 해석한다.
 *
 * UTF-8 은 직접 해석하고(빠름), EUC-KR 등 다른 문자셋은 JDK 디코더를 쓴다.
 */
/** 코드포인트 받는 쪽. 일반 람다((Int) -> Unit)는 글자마다 박싱이 생겨 대량 출력에서 느리다. */
fun interface CodePointSink {
    fun put(cp: Int)
}

class TextDecoder(charset: Charset) {
    private val utf8 = charset == Charsets.UTF_8

    // UTF-8 상태
    private var cp = 0
    private var need = 0
    private var min = 0

    // 그 밖의 문자셋
    private val decoder = if (utf8) null else charset.newDecoder()
        .onMalformedInput(CodingErrorAction.REPLACE)
        .onUnmappableCharacter(CodingErrorAction.REPLACE)
    private var leftover = ByteArray(0)
    private var highSurrogate = 0.toChar()

    fun decode(bytes: ByteArray, off: Int, len: Int, out: CodePointSink) {
        if (utf8) decodeUtf8(bytes, off, len, out) else decodeOther(bytes, off, len, out)
    }

    private fun decodeUtf8(bytes: ByteArray, off: Int, len: Int, out: CodePointSink) {
        for (i in off until off + len) {
            val b = bytes[i].toInt() and 0xFF
            if (need > 0) {
                if (b and 0xC0 == 0x80) {
                    cp = (cp shl 6) or (b and 0x3F)
                    if (--need == 0) {
                        out.put(if (cp < min || cp in 0xD800..0xDFFF || cp > 0x10FFFF) 0xFFFD else cp)
                    }
                    continue
                }
                // 이어져야 할 바이트가 끊겼다 — 깨진 문자로 내보내고 이 바이트는 새로 해석한다.
                need = 0
                out.put(0xFFFD)
            }
            when {
                b < 0x80 -> out.put(b)
                b in 0xC2..0xDF -> { cp = b and 0x1F; need = 1; min = 0x80 }
                b in 0xE0..0xEF -> { cp = b and 0x0F; need = 2; min = 0x800 }
                b in 0xF0..0xF4 -> { cp = b and 0x07; need = 3; min = 0x10000 }
                else -> out.put(0xFFFD)
            }
        }
    }

    private fun decodeOther(bytes: ByteArray, off: Int, len: Int, out: CodePointSink) {
        val dec = decoder!!
        val input = ByteBuffer.allocate(leftover.size + len)
        input.put(leftover).put(bytes, off, len).flip()
        val chars = CharBuffer.allocate(input.remaining() * 2 + 4)
        dec.decode(input, chars, false)
        chars.flip()
        while (chars.hasRemaining()) {
            val c = chars.get()
            if (highSurrogate != 0.toChar()) {
                val h = highSurrogate
                highSurrogate = 0.toChar()
                if (Character.isLowSurrogate(c)) { out.put(Character.toCodePoint(h, c)); continue }
                out.put(0xFFFD)
            }
            if (Character.isHighSurrogate(c)) highSurrogate = c else out.put(c.code)
        }
        leftover = ByteArray(input.remaining()).also { input.get(it) }
    }
}
