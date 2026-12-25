// v2026.12.25
package android.accounts

import android.content.Intent
import android.os.Bundle

data class Account(val name: String, val type: String)

object AccountManager {
    const val KEY_ACCOUNT_NAME = "authAccount"
    const val CHOOSE = "kue.accounts"

    fun newChooseAccountIntent(
        chosen: Account?,
        among: List<Account>?,
        kinds: Array<String>?,
        words: String?,
        pass: String?,
        needs: Array<String>?,
        more: Bundle?,
    ): Intent = Intent(CHOOSE)
}
