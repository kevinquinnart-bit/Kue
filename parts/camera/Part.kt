// v2026.12.25
package kue.parts

import android.net.Uri
import java.io.File
import kue.base.Cameras
import kue.base.Phone
import kue.base.toBytes
import kue.base.writeBytes
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.darwin.NSObject

/** The iPhone's own camera page, for one photo. */
fun camera() {
    var held: Any? = null
    Cameras.way = { to, done ->
        Phone.onMain {
            val camera = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
            if (!UIImagePickerController.isSourceTypeAvailable(camera)) done(false)
            else {
                val page = UIImagePickerController()
                page.sourceType = camera
                val said = Taken { image ->
                    held = null
                    page.dismissViewControllerAnimated(true, null)
                    done(image != null && write(image, to))
                }
                held = said
                page.delegate = said
                Phone.present(page)
            }
        }
    }
}

private fun write(image: UIImage, to: Uri): Boolean {
    val bytes = UIImageJPEGRepresentation(image, 0.9)?.toBytes() ?: return false
    return runCatching {
        if (to.scheme == "file") File(to.path!!).writeBytes(bytes)
        else Phone.app.contentResolver.openOutputStream(to)!!.use { it.write(bytes) }
    }
        .isSuccess
}

private class Taken(private val then: (UIImage?) -> Unit) :
    NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
    override fun imagePickerController(
        picker: UIImagePickerController,
        didFinishPickingMediaWithInfo: Map<Any?, *>,
    ) = then(didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage)

    override fun imagePickerControllerDidCancel(picker: UIImagePickerController) = then(null)
}
