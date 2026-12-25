// v2026.12.25
package android.app.role

import android.content.Intent

class RoleManager {
    fun isRoleAvailable(which: String): Boolean = false

    fun isRoleHeld(which: String): Boolean = false

    fun createRequestRoleIntent(which: String): Intent = Intent()

    companion object {
        const val ROLE_HOME = "android.app.role.HOME"
        const val ROLE_ASSISTANT = "android.app.role.ASSISTANT"
        const val ROLE_DIALER = "android.app.role.DIALER"
        const val ROLE_SMS = "android.app.role.SMS"
    }
}
