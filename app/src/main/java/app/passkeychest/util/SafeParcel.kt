package app.passkeychest.util

import android.os.Parcel

/*
 * Google Play Services' "safe parcel", the layout of the objects it exchanges with apps: a header
 * with a marker and the object's size, then fields with a number and a size each.
 */

private const val OBJECT_MAGIC = 0x4F45

/** The part of a [Parcel] that finding an object's fields needs, so that it can be tested without Android. */
internal interface ParcelCursor {
    val size: Int
    var position: Int
    /** As [Parcel.readInt]: 0, without moving, when fewer than four bytes are left. */
    fun readInt(): Int
}

internal fun Parcel.cursor(): ParcelCursor {
    val parcel = this
    return object : ParcelCursor {
        override val size get() = parcel.dataSize()
        override var position
            get() = parcel.dataPosition()
            set(value) = parcel.setDataPosition(value)
        override fun readInt() = parcel.readInt()
    }
}

/**
 * Where the value of each field of the object at the cursor starts, by field number; null if no
 * well-formed object is there. An object is a header with a marker and its total size, then
 * fields with a number and a size each. Every size is checked against the end of what contains
 * it, and empty fields are left out.
 */
internal fun ParcelCursor.objectFields(): Map<Int, Int>? {
    val (marker, size) = readFieldHeader() ?: return null
    val end = endOf(size, this.size)
    if (marker != OBJECT_MAGIC || end == null) return null
    val fields = HashMap<Int, Int>()
    while (position < end) {
        val (id, length) = readFieldHeader() ?: return null
        val next = endOf(length, end) ?: return null
        if (length > 0) fields[id] = position
        position = next
    }
    return fields
}

/**
 * A field's number and its size in bytes; sizes over 16 bits follow in an int of their own. Null
 * if the data ends first: reading past the end gives zeros without moving, which would otherwise
 * look like an endless run of empty fields.
 */
private fun ParcelCursor.readFieldHeader(): Pair<Int, Int>? {
    if (size - position < Int.SIZE_BYTES) return null
    val header = readInt()
    if (header ushr 16 != 0xFFFF) return (header and 0xFFFF) to (header ushr 16)
    if (size - position < Int.SIZE_BYTES) return null
    return (header and 0xFFFF) to readInt()
}

/** Where [size] bytes from here end, or null if that is outside [limit]. */
private fun ParcelCursor.endOf(size: Int, limit: Int): Int? =
    if (size < 0 || size > limit - position) null else position + size

/** Writes an object whose fields [body] writes with [writeField]. */
internal fun Parcel.writeObject(body: Parcel.() -> Unit) = writeField(OBJECT_MAGIC, body)

/** Writes field [id] with the value that [body] writes. */
internal fun Parcel.writeField(id: Int, body: Parcel.() -> Unit) {
    // The size takes an int of its own, filled in once it is known.
    writeInt(id or (0xFFFF shl 16))
    writeInt(0)
    val start = dataPosition()
    body()
    val end = dataPosition()
    setDataPosition(start - Int.SIZE_BYTES)
    writeInt(end - start)
    setDataPosition(end)
}
