package art.kquinn.kuetv

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlin.concurrent.thread

class CheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val what = intent.getStringExtra("do").orEmpty()
        thread {
            val said = runCatching { act(app, what, intent) }.getOrElse { it.toString() }
            Log.i("KueCheck", "$what: $said")
        }
    }

    private fun act(app: Context, what: String, intent: Intent): String =
        when (what) {
            "home on" -> TvHome.set(app, "127.0.0.1", true) { Log.i("KueCheck", "says: $it") }
            "home off" -> TvHome.set(app, "127.0.0.1", false) { Log.i("KueCheck", "says: $it") }
            "watcher" -> TvStart.onTv(app) { Log.i("KueCheck", "says: $it") }
            "pref" -> {
                val e = app.getSharedPreferences(intent.getStringExtra("file"), Context.MODE_PRIVATE).edit()
                val key = intent.getStringExtra("key")
                val v = intent.getStringExtra("value").orEmpty()
                when (intent.getStringExtra("type")) {
                    "set" -> e.putStringSet(key, v.split(',').toSet())
                    "bool" -> e.putBoolean(key, v == "true")
                    else -> e.putString(key, v)
                }
                e.commit().toString()
            }
            "key" -> {
                val dir = java.io.File(app.filesDir, "tv-key").apply { mkdirs() }
                for (name in listOf("adbkey", "adbkey.pub"))
                    java.io.File(dir, name).writeBytes(java.util.Base64.getDecoder().decode(intent.getStringExtra(name)))
                "KueTV has it"
            }
            "trust" -> CheckTrust.ask(app)
            "forget the key" -> java.io.File(app.filesDir, "tv-key").deleteRecursively().toString()
            "state" ->
                "home screen " + TvHome.isOn(app) + ", watcher set " + Launcher.isHome(app) + ", running " + (HomeGuard.running != null) +
                    ", others off " + TvHome.switchedOff(app) + ", left " + HomeGuard.left(app) + ", in front " + HomeGuard.inFront + ", entry " +
                    app.packageManager.getComponentEnabledSetting(ComponentName(app.packageName, "art.kquinn.kuetv.TvHome"))
            else -> "?"
        }
}
