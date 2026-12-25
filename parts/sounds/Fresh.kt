// v2026.12.25
package kue.parts.sounds

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import platform.AVFoundation.AVAssetExportPresetPassthrough
import platform.AVFoundation.AVAssetExportSession
import platform.AVFoundation.AVAssetExportSessionStatusCompleted
import platform.AVFoundation.AVFileTypeAppleM4A
import platform.AVFoundation.AVURLAsset
import platform.Foundation.NSURL

/** The sound of an M4A copied, untouched, into a new file of the same kind. */
object Fresh {
    fun copy(from: File, to: File): Boolean {
        to.delete()
        val asset = AVURLAsset(uRL = NSURL.fileURLWithPath(from.path), options = null)
        val way = AVAssetExportSession(asset = asset, presetName = AVAssetExportPresetPassthrough)
        way.outputURL = NSURL.fileURLWithPath(to.path)
        way.outputFileType = AVFileTypeAppleM4A
        val done = CountDownLatch(1)
        way.exportAsynchronouslyWithCompletionHandler { done.countDown() }
        done.await(5, TimeUnit.MINUTES)
        return way.status == AVAssetExportSessionStatusCompleted && to.length() > 0
    }
}
