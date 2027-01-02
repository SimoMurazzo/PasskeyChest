package app.passkeychest.transfer

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** The data isn't JSON as far as it was read. Says nothing about its contents, which may be secret. */
internal class JsonScanException : IllegalArgumentException("Malformed JSON")

/**
 * Walks through JSON in a byte array and turns only what it is asked for into text. What an app
 * sends in a transfer may include the user's passwords, and text made from them could not be wiped.
 */
internal class JsonScanner(private val bytes: ByteArray, var position: Int = 0) {
    private companion object {
        const val MAX_DEPTH = 64
        /** Longer names and types than this are none the app knows. */
        const val MAX_NAME = 64
    }

    private fun fail(): Nothing = throw JsonScanException()

    private fun peek(): Int {
        while (position < bytes.size && bytes[position].toInt() in intArrayOf(0x20, 0x09, 0x0A, 0x0D)) position++
        if (position >= bytes.size) fail()
        return bytes[position].toInt()
    }

    private fun take(c: Char): Boolean = (peek() == c.code).also { if (it) position++ }

    private fun expect(c: Char) { if (!take(c)) fail() }

    /** Calls [field] with the name of each field, at its value, which [field] has to read or skip. */
    fun readObject(field: (String) -> Unit) {
        expect('{')
        if (take('}')) return
        do {
            val name = readText(MAX_NAME) ?: ""
            expect(':')
            field(name)
        } while (take(','))
        expect('}')
    }

    /** As [readObject] for an array's elements; anything else than an array is skipped. */
    fun readArray(element: () -> Unit) {
        if (peek() != '['.code) return skip()
        position++
        if (take(']')) return
        do element() while (take(','))
        expect(']')
    }

    val atObject: Boolean get() = peek() == '{'.code

    /** Moves past a value without reading it. */
    fun skip() = skip(0)

    private fun skip(depth: Int) {
        if (depth > MAX_DEPTH) fail()
        when (peek().toChar()) {
            '"' -> skipString()
            '{' -> {
                position++
                if (take('}')) return
                do {
                    if (peek() != '"'.code) fail()
                    skipString()
                    expect(':')
                    skip(depth + 1)
                } while (take(','))
                expect('}')
            }
            '[' -> {
                position++
                if (take(']')) return
                do skip(depth + 1) while (take(','))
                expect(']')
            }
            else -> {
                // A number, true, false or null.
                val start = position
                while (position < bytes.size && bytes[position].toInt().toChar().let { it.isLetterOrDigit() || it in "+-." }) position++
                if (position == start) fail()
            }
        }
    }

    /** Moves past a string; returns where its contents start and end. */
    private fun skipString(): IntRange {
        expect('"')
        val start = position
        while (position < bytes.size) {
            when (bytes[position].toInt()) {
                '"'.code -> return start until position++
                '\\'.code -> position += 2
                else -> position++
            }
        }
        fail()
    }

    /** The bytes of a string without escapes, for the caller to wipe; null for any other value. */
    fun readRaw(): ByteArray? {
        if (peek() != '"'.code) { skip(); return null }
        val range = skipString()
        val out = bytes.copyOfRange(range.first, range.last + 1)
        return if (out.any { it == '\\'.code.toByte() }) { out.fill(0); null } else out
    }

    /** A string of at most [maxBytes] bytes; null, and no text made, for a longer one or any other value. */
    fun readText(maxBytes: Int): String? {
        if (peek() != '"'.code) { skip(); return null }
        val range = skipString()
        if (range.last + 1 - range.first > maxBytes) return null
        val text = runCatching {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes, range.first, range.last + 1 - range.first)).toString()
        }.getOrElse { fail() }
        return if ('\\' in text) unescape(text) else text
    }

    private fun unescape(s: String): String = buildString {
        var i = 0
        while (i < s.length) {
            val c = s[i++]
            if (c != '\\') { append(c); continue }
            when (val e = s.getOrNull(i++) ?: fail()) {
                '"', '\\', '/' -> append(e)
                'b' -> append('\b')
                'f' -> append('\u000C')
                'n' -> append('\n')
                'r' -> append('\r')
                't' -> append('\t')
                'u' -> {
                    if (i + 4 > s.length) fail()
                    append((s.substring(i, i + 4).toIntOrNull(16) ?: fail()).toChar())
                    i += 4
                }
                else -> fail()
            }
        }
    }

    /** A whole number; null for any other value. */
    fun readLong(): Long? {
        val c = peek().toChar()
        if (c != '-' && !c.isDigit()) { skip(); return null }
        val start = position
        skip()
        if (position - start > 20) return null
        return String(bytes, start, position - start, Charsets.US_ASCII).toLongOrNull()
    }
}
