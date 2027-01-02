package app.passkeychest.provider

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Parcel
import app.passkeychest.util.cursor
import app.passkeychest.util.objectFields

/** A signal as Google Play Services hands it over: its type, and the data with the sender's identity. */
internal class SignalParcel(val type: String, val data: Bundle)

private const val FIELD_TYPE = 1
private const val FIELD_DATA = 3

/**
 * Reads the first argument of a call from Play Services, if it has the shape of a signal request;
 * null for anything else. The layout is Play Services' "safe parcel": see [objectFields].
 */
@SuppressLint("ParcelClassLoader") // no class loader: the data holds framework classes only
internal fun Parcel.readSignal(): SignalParcel? {
    if (readInt() == 0) return null // a null argument
    val fields = cursor().objectFields() ?: return null
    val type = fields[FIELD_TYPE]?.let { setDataPosition(it); readString() } ?: return null
    val data = fields[FIELD_DATA]?.let { setDataPosition(it); readBundle(null) } ?: return null
    return SignalParcel(type, data)
}
