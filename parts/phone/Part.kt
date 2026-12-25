// v2026.12.25
package kue.parts

import android.app.AppOpsManager
import android.app.role.RoleManager
import android.app.usage.UsageStatsManager
import android.content.pm.LauncherApps
import android.telecom.TelecomManager
import kue.base.Services

/**
 * What an Android home screen asks of its phone and an iPhone doesn't let an app do: other apps' own icons, boxes and
 * shortcuts, being the home screen, the call list. Each answers that there is none.
 */
fun phone() {
    Services.makers[LauncherApps::class] = { LauncherApps() }
    Services.makers[RoleManager::class] = { RoleManager() }
    Services.makers[TelecomManager::class] = { TelecomManager() }
    Services.makers[AppOpsManager::class] = { AppOpsManager() }
    Services.makers[UsageStatsManager::class] = { UsageStatsManager() }
}
