// v2026.12.25
package kue.parts

import android.net.Uri
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kue.base.Phone
import kue.base.nowMillis
import platform.Foundation.NSURL
import platform.QuickLook.QLPreviewController
import platform.QuickLook.QLPreviewControllerDataSourceProtocol
import platform.QuickLook.QLPreviewControllerDelegateProtocol
import platform.QuickLook.QLPreviewItemEditingMode
import platform.QuickLook.QLPreviewItemEditingModeCreateCopy
import platform.QuickLook.QLPreviewItemProtocol
import platform.darwin.NSInteger
import platform.darwin.NSObject

/** The iPhone's own page for drawing and writing on a photo. What is made there is kept as a new photo. */
object Markup {
    private var held: Any? = null

    fun open(at: Uri) {
        val asset = PhotoShelf.id(at)?.let { PhotoShelf.asset(it) } ?: return
        MainScope().launch(Dispatchers.IO) {
            val name = PhotoShelf.piece(asset)?.originalFilename ?: "photo.jpg"
            val file = PhotoShelf.whole(asset)
            val named = File(File(Phone.app.cacheDir, "markup").apply { mkdirs() }, name)
            named.delete()
            file.renameTo(named)
            Phone.onMain { show(named, name) }
        }
    }

    private fun show(file: File, name: String) {
        val item = NSURL.fileURLWithPath(file.path)
        val said =
            object : NSObject(), QLPreviewControllerDataSourceProtocol, QLPreviewControllerDelegateProtocol {
                override fun numberOfPreviewItemsInPreviewController(controller: QLPreviewController): NSInteger = 1

                @Suppress("CAST_NEVER_SUCCEEDS")
                override fun previewController(
                    controller: QLPreviewController,
                    previewItemAtIndex: NSInteger,
                ): QLPreviewItemProtocol = item as QLPreviewItemProtocol

                override fun previewController(
                    controller: QLPreviewController,
                    editingModeForPreviewItem: QLPreviewItemProtocol,
                ): QLPreviewItemEditingMode = QLPreviewItemEditingModeCreateCopy

                override fun previewController(
                    controller: QLPreviewController,
                    didSaveEditedCopyOfPreviewItem: QLPreviewItemProtocol,
                    atURL: NSURL,
                ) {
                    val made = File(Phone.app.cacheDir, "edited-" + nowMillis() + "." + name.substringAfterLast('.'))
                    if (!File(atURL.path.orEmpty()).renameTo(made)) return
                    MainScope().launch(Dispatchers.IO) {
                        runCatching { PhotoShelf.add(made, name, false, 0, "") }
                        made.delete()
                    }
                }

                override fun previewControllerDidDismiss(controller: QLPreviewController) {
                    held = null
                }
            }
        val page = QLPreviewController()
        page.dataSource = said
        page.delegate = said
        held = said
        Phone.present(page)
    }
}
