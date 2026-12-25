// v2026.12.25
package kue.base

import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import platform.Foundation.NSItemProvider
import platform.Foundation.NSURL
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerConfigurationAssetRepresentationModeCompatible
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.darwin.NSObject

/** The iPhone's own page for picking photos: the app sees only the ones picked, so there is nothing to allow. */
object PhotoPicker {
    private var held: Any? = null

    fun show(most: Int, kind: Any?, then: (List<Uri>) -> Unit) = Phone.onMain {
        val how = PHPickerConfiguration()
        how.selectionLimit = most.toLong()
        how.preferredAssetRepresentationMode = PHPickerConfigurationAssetRepresentationModeCompatible
        if (kind == ActivityResultContracts.PickVisualMedia.ImageOnly) how.filter = PHPickerFilter.imagesFilter
        if (kind == ActivityResultContracts.PickVisualMedia.VideoOnly) how.filter = PHPickerFilter.videosFilter
        val page = PHPickerViewController(how)
        val said =
            object : NSObject(), PHPickerViewControllerDelegateProtocol {
                override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
                    held = null
                    picker.dismissViewControllerAnimated(true, null)
                    copy(didFinishPicking.filterIsInstance<PHPickerResult>().map { it.itemProvider }, then)
                }
            }
        held = said
        page.delegate = said
        Phone.present(page)
    }

    /** The phone lends each file only for a moment, so it is copied into the app's own room. */
    private fun copy(from: List<NSItemProvider>, then: (List<Uri>) -> Unit) {
        if (from.isEmpty()) return then(emptyList())
        val out = arrayOfNulls<Uri>(from.size)
        val left = AtomicInteger(from.size)
        val room = File(Phone.app.cacheDir, "picked/" + nowMillis()).apply { mkdirs() }
        from.forEachIndexed { i, p ->
            val kinds = p.registeredTypeIdentifiers.map { it.toString() }
            val kind =
                kinds.firstOrNull { "movie" in it || "video" in it || "mpeg" in it }
                    ?: kinds.firstOrNull()
                    ?: "public.image"
            p.loadFileRepresentationForTypeIdentifier(kind) { url: NSURL?, _ ->
                url?.path?.let { path ->
                    val to = File(File(room, i.toString()).apply { mkdirs() }, File(path).name)
                    if (runCatching { File(path).copyTo(to, true) }.isSuccess) out[i] = Uri.fromFile(to)
                }
                if (left.decrementAndGet() == 0) Phone.onMain { then(out.filterNotNull()) }
            }
        }
    }
}

/** The camera, for the apps that have one: they put their own way here. */
object Cameras {
    var way: ((Uri, (Boolean) -> Unit) -> Unit)? = null

    fun photo(to: Uri, done: (Boolean) -> Unit) = way?.invoke(to, done) ?: done(false)
}
