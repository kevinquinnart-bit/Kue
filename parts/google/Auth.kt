// v2026.12.25
package com.google.android.gms.auth

import android.content.Context
import kue.parts.GoogleDoor

object GoogleAuthUtil {
    fun clearToken(context: Context, token: String) = GoogleDoor.drop(token)
}
