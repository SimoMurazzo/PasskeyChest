package app.passkeychest.provider

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Parcel

/** A signal as Google Play Services hands it over: its type, and the data with the sender's identity. */
internal class SignalParcel(val type: String, val data: Bundle)

private const val OBJECT_MAGIC = 0x4F45
private const val FIELD_TYPE = 1
private const val FIELD_DATA = 3

/**
 * Reads the first argument of a call from Play Services, if it has the shape of a signal request;
 * null for anything else. The layout is Play Services' "safe parcel": a header with a marker and
 * the total size, then fields with a number and a size each. Every size is checked against the end
 * of what contains it.
 */
@SuppressLint("ParcelClassLoader") // no class loader: the data holds framework classes only
internal fun Parcel.readSignal(): SignalParcel? {
    if (readInt() == 0) return null // a null argument
    val (marker, size) = readFieldHeader()
    val end = endOf(size, dataSize())
    if (marker != OBJECT_MAGIC || end == null) return null
    var type: String? = null
    var data: Bundle? = null
    while (dataPosition() < end) {
        val (id, length) = readFieldHeader()
        val next = endOf(length, end) ?: return null
        if (length > 0) when (id) {
            FIELD_TYPE -> type = readString()
            FIELD_DATA -> data = readBundle(null)
        }
        setDataPosition(next)
    }
    return SignalParcel(type ?: return null, data ?: return null)
}

/** A field's number and its size in bytes; sizes over 16 bits follow in an int of their own. */
private fun Parcel.readFieldHeader(): Pair<Int, Int> {
    val header = readInt()
    val size = header ushr 16
    return (header and 0xFFFF) to (if (size == 0xFFFF) readInt() else size)
}

/** Where [size] bytes from here end, or null if that is outside [limit]. */
private fun Parcel.endOf(size: Int, limit: Int): Int? =
    if (size < 0 || size > limit - dataPosition()) null else dataPosition() + size
