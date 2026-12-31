// v2026.12.31
package kue.parts

import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import kue.base.Doors
import kue.base.Phone
import kue.base.readBytes
import kue.base.toNSData
import platform.Foundation.NSError
import platform.MessageUI.MFMailComposeResult
import platform.MessageUI.MFMailComposeViewController
import platform.MessageUI.MFMailComposeViewControllerDelegateProtocol
import platform.darwin.NSObject

/**
 * Something sent to people by their addresses: the iPhone's own mail page, filled in, where Mail is set up. Without it
 * the share sheet takes it, which knows no addresses.
 */
fun post() {
    Doors.more += { asked ->
        val what = if (asked.action == Intent.ACTION_CHOOSER) asked.getParcelableExtra(Intent.EXTRA_INTENT) as? Intent else asked
        val to = (what?.extras?.get(Intent.EXTRA_EMAIL) as? Array<*>)?.filterIsInstance<String>().orEmpty()
        val mine = what?.action == Intent.ACTION_SEND && to.isNotEmpty() && MFMailComposeViewController.canSendMail()
        if (mine) Phone.onMain { Post.write(what, to) }
        mine
    }
}

private object Post {
    private var held: Closes? = null

    fun write(what: Intent, to: List<String>) {
        val page = MFMailComposeViewController()
        page.setToRecipients(to)
        page.setSubject(what.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty())
        page.setMessageBody(what.getStringExtra(Intent.EXTRA_TEXT).orEmpty(), false)
        (what.extras?.get(Intent.EXTRA_STREAM) as? Uri)?.let { file ->
            val name = file.lastPathSegment?.substringAfterLast('/').orEmpty().ifEmpty { "file" }
            val kind = what.type ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.')) ?: "application/octet-stream"
            runCatching { Phone.app.contentResolver.openInputStream(file)?.use { it.readBytes() } }
                .getOrNull()
                ?.let { page.addAttachmentData(it.toNSData(), kind, name) }
        }
        val closes = Closes()
        held = closes
        page.mailComposeDelegate = closes
        Phone.present(page)
    }

    private class Closes : NSObject(), MFMailComposeViewControllerDelegateProtocol {
        override fun mailComposeController(
            controller: MFMailComposeViewController,
            didFinishWithResult: MFMailComposeResult,
            error: NSError?,
        ) {
            held = null
            controller.dismissViewControllerAnimated(true, null)
        }
    }
}
