package app.passkeychest.transfer

import java.io.InputStream

/** Collects bytes like a ByteArrayOutputStream, but leaves no copy behind when it grows, and can be wiped. */
internal class WipeableBuffer(capacity: Int = 8 * 1024) : AutoCloseable {
    private var bytes = ByteArray(capacity)
    var size = 0
        private set

    private fun reserve(extra: Int) {
        if (size + extra <= bytes.size) return
        val larger = bytes.copyOf(maxOf(size + extra, bytes.size * 2))
        bytes.fill(0)
        bytes = larger
    }

    fun append(data: ByteArray) {
        reserve(data.size)
        data.copyInto(bytes, size)
        size += data.size
    }

    /** Reads [input] to its end; false if it holds more than [limit] bytes. */
    fun readFrom(input: InputStream, limit: Int): Boolean {
        while (true) {
            reserve(8 * 1024)
            val n = input.read(bytes, size, bytes.size - size)
            if (n < 0) return true
            size += n
            if (size > limit) return false
        }
    }

    /** A copy of what was collected, for the caller to wipe. */
    fun toByteArray(): ByteArray = bytes.copyOf(size)

    override fun close() { bytes.fill(0); size = 0 }
}
