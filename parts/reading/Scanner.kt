// v2026.12.25
package com.google.mlkit.vision.documentscanner

import android.app.Activity
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Parcelable
import androidx.activity.result.ActivityResult
import com.google.android.gms.tasks.Task
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kue.base.Phone
import kue.base.nowMillis
import kue.base.toBytes
import kue.base.writeBytes
import platform.Foundation.NSError
import platform.PDFKit.PDFDocument
import platform.PDFKit.PDFPage
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.VisionKit.VNDocumentCameraScan
import platform.VisionKit.VNDocumentCameraViewController
import platform.VisionKit.VNDocumentCameraViewControllerDelegateProtocol
import platform.darwin.NSObject

class GmsDocumentScannerOptions private constructor(internal val most: Int, internal val pdf: Boolean) {
    class Builder {
        private var most = 100
        private var kinds: List<Int> = emptyList()

        fun setGalleryImportAllowed(yes: Boolean): Builder = this

        fun setPageLimit(to: Int): Builder = apply { most = to }

        fun setResultFormats(first: Int, vararg more: Int): Builder = apply { kinds = listOf(first) + more.toList() }

        fun setScannerMode(to: Int): Builder = this

        fun build(): GmsDocumentScannerOptions = GmsDocumentScannerOptions(most, RESULT_FORMAT_PDF in kinds)
    }

    companion object {
        const val RESULT_FORMAT_JPEG = 101
        const val RESULT_FORMAT_PDF = 102
        const val SCANNER_MODE_FULL = 1
    }
}

class GmsDocumentScanningResult internal constructor(val pages: List<Page>?, val pdf: Pdf?) : Parcelable {
    class Page internal constructor(val imageUri: Uri)

    class Pdf internal constructor(val uri: Uri, val pageCount: Int)

    companion object {
        fun fromActivityResultIntent(data: Intent?): GmsDocumentScanningResult? =
            data?.getParcelableExtra("scan") as? GmsDocumentScanningResult
    }
}

/** The iPhone's own page for scanning papers: it finds each paper's edges and flattens it. */
class GmsDocumentScanner internal constructor(private val how: GmsDocumentScannerOptions) {
    fun getStartScanIntent(activity: Activity): Task<IntentSender> = Task {
        if (!VNDocumentCameraViewController.supported) throw IOException("this iPhone has no scanner")
        IntentSender({ done -> open(done) }) {}
    }

    private fun open(done: (ActivityResult) -> Unit) = Phone.onMain {
        val page = VNDocumentCameraViewController()
        val said = Scanned { scan ->
            held = null
            page.dismissViewControllerAnimated(true, null)
            if (scan == null) done(ActivityResult(Activity.RESULT_CANCELED, null))
            else
                MainScope().launch(Dispatchers.IO) {
                    val kept = runCatching { keep(scan) }.getOrNull()
                    val data = Intent().putExtra("scan", kept)
                    val well = if (kept == null) Activity.RESULT_CANCELED else Activity.RESULT_OK
                    Phone.onMain { done(ActivityResult(well, data)) }
                }
        }
        held = said
        page.delegate = said
        Phone.present(page)
    }

    /** Each page as a picture, and all of them as one PDF. */
    private fun keep(scan: VNDocumentCameraScan): GmsDocumentScanningResult {
        val room = File(Phone.app.cacheDir, "scan/" + nowMillis()).apply { mkdirs() }
        val pages = ArrayList<GmsDocumentScanningResult.Page>()
        val pdf = PDFDocument()
        for (i in 0 until minOf(scan.pageCount.toInt(), how.most)) {
            val jpeg = UIImageJPEGRepresentation(scan.imageOfPageAtIndex(i.toULong()), 0.8) ?: continue
            val file = File(room, "page" + (i + 1) + ".jpg")
            file.writeBytes(jpeg.toBytes())
            pages += GmsDocumentScanningResult.Page(Uri.fromFile(file))
            // The PDF is made from the smaller picture, or a few pages would come to a great size.
            val small = UIImage.imageWithData(jpeg)
            if (how.pdf && small != null) pdf.insertPage(PDFPage(image = small), pdf.pageCount)
        }
        val whole = File(room, "scan.pdf")
        val made = how.pdf && pages.isNotEmpty() && pdf.writeToFile(whole.path)
        return GmsDocumentScanningResult(
            pages,
            if (made) GmsDocumentScanningResult.Pdf(Uri.fromFile(whole), pages.size) else null,
        )
    }

    private class Scanned(private val then: (VNDocumentCameraScan?) -> Unit) :
        NSObject(), VNDocumentCameraViewControllerDelegateProtocol {
        override fun documentCameraViewController(
            controller: VNDocumentCameraViewController,
            didFinishWithScan: VNDocumentCameraScan,
        ) = then(didFinishWithScan)

        override fun documentCameraViewControllerDidCancel(controller: VNDocumentCameraViewController) = then(null)

        override fun documentCameraViewController(
            controller: VNDocumentCameraViewController,
            didFailWithError: NSError,
        ) = then(null)
    }

    private companion object {
        var held: Any? = null
    }
}

object GmsDocumentScanning {
    fun getClient(how: GmsDocumentScannerOptions): GmsDocumentScanner = GmsDocumentScanner(how)
}
