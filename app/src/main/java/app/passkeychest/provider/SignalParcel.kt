package app.passkeychest.provider

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Parcel

/** A signal as Google Play Services hands it over: its type, and the data with the sender's identity. */
internal class SignalParcel(val type: String, val data: Bundle)

private const val OBJECT_MAGIC = 0x4F45
private const val FIELD_TYPE = 1
private const val FIELD_DATA = 3

/** The part of a [Parcel] that finding an object's fields needs, so that it can be tested without Android. */
internal interface ParcelCursor {
    val size: Int
    var position: Int
    /** As [Parcel.readInt]: 0, without moving, when fewer than four bytes are left. */
    fun readInt(): Int
}

/**
 * Reads the first argument of a call from Play Services, if it has the shape of a signal request;
 * null for anything else. The layout is Play Services' "safe parcel": see [objectFields].
 */
@SuppressLint("ParcelClassLoader") // no class loader: the data holds framework classes only
internal fun Parcel.readSignal(): SignalParcel? {
    if (readInt() == 0) return null // a null argument
    val parcel = this
    val fields = object : ParcelCursor {
        override val size get() = parcel.dataSize()
        override var position
            get() = parcel.dataPosition()
            set(value) = parcel.setDataPosition(value)
        override fun readInt() = parcel.readInt()
    }.objectFields() ?: return null
    val type = fields[FIELD_TYPE]?.let { setDataPosition(it); readString() } ?: return null
    val data = fields[FIELD_DATA]?.let { setDataPosition(it); readBundle(null) } ?: return null
    return SignalParcel(type, data)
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
