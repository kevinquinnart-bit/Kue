// v2026.12.25
package androidx.health.connect.client.records.metadata

class DataOrigin(val packageName: String) {
    override fun equals(other: Any?): Boolean = other is DataOrigin && other.packageName == packageName

    override fun hashCode(): Int = packageName.hashCode()
}

class Device(val type: Int) {
    companion object {
        const val TYPE_UNKNOWN = 0
        const val TYPE_WATCH = 1
        const val TYPE_PHONE = 2
    }
}

class Metadata
internal constructor(
    val dataOrigin: DataOrigin,
    val clientRecordId: String? = null,
    val clientRecordVersion: Long = 0,
    val device: Device? = null,
) {
    companion object {
        fun autoRecorded(clientRecordId: String, clientRecordVersion: Long, device: Device): Metadata =
            Metadata(DataOrigin(""), clientRecordId, clientRecordVersion, device)
    }
}
