// v2026.12.25
package androidx.activity.result

import android.app.Activity
import android.content.Intent
import android.content.IntentSender
import androidx.activity.result.contract.ActivityResultContract
import kue.base.Phone

class ActivityResult(val resultCode: Int, val data: Intent?)

/** Asks for something and hands the answer on. */
class ActivityResultLauncher<I> internal constructor(private val ask: (I, () -> Unit) -> Unit) {
    internal companion object {
        operator fun <I, O> invoke(contract: ActivityResultContract<I, O>, then: () -> (O) -> Unit) =
            invoke({ contract }, then)

        operator fun <I, O> invoke(contract: () -> ActivityResultContract<I, O>, then: () -> (O) -> Unit) =
            ActivityResultLauncher<I> { input, _ ->
                contract().run(input) { out -> Phone.onMain { then()(out) } }
            }
    }

    fun launch(input: I) = ask(input) {}

    fun launch(input: I, options: Any?) = ask(input) {}

    fun unregister() {}
}

class IntentSenderRequest private constructor(val intentSender: IntentSender) {
    class Builder(private val sender: IntentSender) {
        fun setFillInIntent(intent: Intent?): Builder = this

        fun build(): IntentSenderRequest = IntentSenderRequest(sender)
    }
}

class PickVisualMediaRequest(val kind: Any?) {
    class Builder {
        private var kind: Any? = null

        fun setMediaType(to: Any): Builder = apply { kind = to }

        fun build(): PickVisualMediaRequest = PickVisualMediaRequest(kind)
    }
}

fun PickVisualMediaRequest(): PickVisualMediaRequest = PickVisualMediaRequest(null)

internal val OK = Activity.RESULT_OK
