// v2026.12.25
package androidx.media3.exoplayer.analytics

/** What goes on inside Android's player. The iPhone's players don't say, so nothing is told. */
interface AnalyticsListener {
    class EventTime

    fun onDroppedVideoFrames(eventTime: EventTime, droppedFrames: Int, elapsedMs: Long) {}

    fun onVideoDecoderInitialized(
        eventTime: EventTime,
        decoderName: String,
        initializedTimestampMs: Long,
        initializationDurationMs: Long,
    ) {}

    fun onVideoCodecError(eventTime: EventTime, videoCodecError: Exception) {}
}
