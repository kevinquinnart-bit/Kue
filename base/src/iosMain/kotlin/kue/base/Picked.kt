// v2026.12.25
package kue.base

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.NSURLBookmarkCreationMinimalBookmark
import platform.Foundation.NSURLBookmarkResolutionWithoutUI
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeFolder
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSObject

/**
 * Files and folders a person picks: opened by their address, and remembered for the next time when the app asks for
 * that.
 */
object Picked {
    private val open = HashMap<String, NSURL>()

    private val prefs
        get() = Phone.app.getSharedPreferences("kue-picked", Context.MODE_PRIVATE)

    /** An address for something just picked, with the phone told the app is using it. */
    fun add(url: NSURL): Uri {
        url.startAccessingSecurityScopedResource()
        val uri = Uri.parse(url.absoluteString ?: "")
        synchronized(open) { open[uri.toString()] = url }
        return uri
    }

    fun keep(uri: Uri) {
        val url = synchronized(open) { open[uri.toString()] } ?: return
        val mark = url.bookmarkDataWithOptions(NSURLBookmarkCreationMinimalBookmark, null, null, null) ?: return
        prefs.edit().putString(uri.toString(), Base64Text.encode(mark.toBytes(), false, true)).apply()
    }

    fun drop(uri: Uri) {
        synchronized(open) { open.remove(uri.toString()) }?.stopAccessingSecurityScopedResource()
        prefs.edit().remove(uri.toString()).apply()
    }

    fun kept(): List<Uri> = prefs.all.keys.map { Uri.parse(it) }

    /** The remembered file or folder at [address], opened again after a restart; its place may have moved. */
    private fun again(address: String): NSURL? {
        synchronized(open) { open[address] }
            ?.let {
                return it
            }
        val mark = prefs.getString(address, null) ?: return null
        val data: NSData = Base64Text.decode(mark, true).toNSData()
        val url =
            NSURL.URLByResolvingBookmarkData(data, NSURLBookmarkResolutionWithoutUI, null, null, null) ?: return null
        url.startAccessingSecurityScopedResource()
        synchronized(open) { open[address] = url }
        return url
    }

    fun file(uri: Uri): File? {
        if (uri.scheme != "file") return null
        val address = uri.toString()
        again(address)?.let {
            return File(it.path ?: return null)
        }
        // Something inside a remembered folder.
        for (k in prefs.all.keys) {
            val folder = k.trimEnd('/')
            if (address.startsWith("$folder/")) {
                val at = again(k)?.path ?: continue
                return File(at, Uri.decode(address.substring(folder.length + 1)))
            }
        }
        return File(uri.path ?: return null)
    }

    fun url(uri: Uri): NSURL? =
        file(uri)?.let { NSURL.fileURLWithPath(it.absolutePath) } ?: NSURL.URLWithString(uri.toString())

    private var held: Any? = null

    private class Answer(private val then: (List<NSURL>) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
            held = null
            then(didPickDocumentsAtURLs.filterIsInstance<NSURL>())
        }

        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
            held = null
            then(emptyList())
        }
    }

    private fun show(picker: UIDocumentPickerViewController, then: (List<NSURL>) -> Unit) {
        val said = Answer(then)
        held = said
        picker.delegate = said
        Phone.present(picker)
    }

    /** Lets the person pick files of the kinds asked for. */
    fun files(kinds: List<String>, many: Boolean, then: (List<Uri>) -> Unit) = Phone.onMain {
        val types = kinds.flatMap { types(it) }.ifEmpty { listOf(UTTypeItem) }
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = types)
        picker.allowsMultipleSelection = many
        show(picker) { l -> then(l.map { add(it) }) }
    }

    private fun types(kind: String): List<UTType> =
        when {
            kind == "*/*" -> listOf(UTTypeItem)
            kind == "image/*" -> listOfNotNull(UTType.typeWithIdentifier("public.image"))
            kind == "video/*" -> listOfNotNull(UTType.typeWithIdentifier("public.movie"))
            kind == "audio/*" -> listOfNotNull(UTType.typeWithIdentifier("public.audio"))
            kind == "text/*" -> listOfNotNull(UTType.typeWithIdentifier("public.text"))
            // A kind the phone has no name for could be any file.
            else -> listOf(UTType.typeWithMIMEType(kind)?.takeIf { !it.dynamic } ?: UTTypeItem)
        }

    fun folder(then: (Uri?) -> Unit) = Phone.onMain {
        show(UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeFolder))) { l ->
            then(l.firstOrNull()?.let { add(it) })
        }
    }

    /**
     * Lets the person say where a new file goes; an empty one is put there, and its address handed back to write to.
     */
    fun fresh(name: String, then: (Uri?) -> Unit) = Phone.onMain {
        val here = File(Phone.app.cacheDir, "new").apply { mkdirs() }
        val file = File(here, name.replace('/', '-'))
        file.writeBytes(ByteArray(0))
        show(
            UIDocumentPickerViewController(forExportingURLs = listOf(NSURL.fileURLWithPath(file.path)), asCopy = false)
        ) { l ->
            then(l.firstOrNull()?.let { add(it) })
        }
    }

    fun bytes(uri: Uri): ByteArray? = file(uri)?.let { f -> FileInputStream(f).use { it.readBytes() } }
}
