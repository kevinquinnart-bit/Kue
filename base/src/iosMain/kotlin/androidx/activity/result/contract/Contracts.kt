// v2026.12.25
package androidx.activity.result.contract

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import kue.base.Cameras
import kue.base.Doors
import kue.base.Permissions
import kue.base.Phone
import kue.base.PhotoPicker
import kue.base.Picked

/** A question for the phone or the person, and the kind of answer it has. */
abstract class ActivityResultContract<I, O> {
    open fun run(input: I, done: (O) -> Unit) {}

    open fun createIntent(context: Context, input: I): Intent = Intent()
}

object ActivityResultContracts {
    class RequestPermission : ActivityResultContract<String, Boolean>() {
        override fun run(input: String, done: (Boolean) -> Unit) =
            Permissions.ask(listOf(input)) { done(it[input] == true) }
    }

    class RequestMultiplePermissions : ActivityResultContract<Array<String>, Map<String, Boolean>>() {
        override fun run(input: Array<String>, done: (Map<String, Boolean>) -> Unit) =
            Permissions.ask(input.toList(), done)
    }

    open class OpenDocument : ActivityResultContract<Array<String>, Uri?>() {
        override fun run(input: Array<String>, done: (Uri?) -> Unit) =
            Picked.files(input.toList(), false) { done(it.firstOrNull()) }
    }

    open class OpenMultipleDocuments : ActivityResultContract<Array<String>, List<Uri>>() {
        override fun run(input: Array<String>, done: (List<Uri>) -> Unit) = Picked.files(input.toList(), true, done)
    }

    open class GetContent : ActivityResultContract<String, Uri?>() {
        override fun run(input: String, done: (Uri?) -> Unit) =
            Picked.files(listOf(input), false) { done(it.firstOrNull()) }
    }

    open class GetMultipleContents : ActivityResultContract<String, List<Uri>>() {
        override fun run(input: String, done: (List<Uri>) -> Unit) = Picked.files(listOf(input), true, done)
    }

    open class OpenDocumentTree : ActivityResultContract<Uri?, Uri?>() {
        override fun run(input: Uri?, done: (Uri?) -> Unit) = Picked.folder(done)
    }

    open class CreateDocument(private val kind: String = "*/*") : ActivityResultContract<String, Uri?>() {
        override fun run(input: String, done: (Uri?) -> Unit) = Picked.fresh(input, done)
    }

    class StartActivityForResult : ActivityResultContract<Intent, ActivityResult>() {
        override fun run(input: Intent, done: (ActivityResult) -> Unit) {
            val own = Doors.asking[input.action]
            if (own != null) return own(input, done)
            runCatching { Doors.open(Phone.app, input) }
            done(ActivityResult(Activity.RESULT_CANCELED, null))
        }
    }

    class StartIntentSenderForResult : ActivityResultContract<IntentSenderRequest, ActivityResult>() {
        override fun run(input: IntentSenderRequest, done: (ActivityResult) -> Unit) {
            input.intentSender.ask?.let {
                return it(done)
            }
            input.intentSender.run()
            done(ActivityResult(Activity.RESULT_OK, null))
        }
    }

    /** Takes a photo with the iPhone's own camera page and writes it to the file named. */
    open class TakePicture : ActivityResultContract<Uri, Boolean>() {
        override fun run(input: Uri, done: (Boolean) -> Unit) = Cameras.photo(input, done)
    }

    open class PickVisualMedia : ActivityResultContract<PickVisualMediaRequest, Uri?>() {
        override fun run(input: PickVisualMediaRequest, done: (Uri?) -> Unit) =
            PhotoPicker.show(1, input.kind) { done(it.firstOrNull()) }

        object ImageOnly

        object VideoOnly

        object ImageAndVideo

        companion object {
            fun isPhotoPickerAvailable(context: Context): Boolean = true
        }
    }

    open class PickMultipleVisualMedia(private val most: Int = 0) :
        ActivityResultContract<PickVisualMediaRequest, List<Uri>>() {
        override fun run(input: PickVisualMediaRequest, done: (List<Uri>) -> Unit) =
            PhotoPicker.show(most, input.kind, done)
    }

    class PickContact : ActivityResultContract<Void?, Uri?>() {
        override fun run(input: Void?, done: (Uri?) -> Unit) = done(null)
    }
}

class Void private constructor()
