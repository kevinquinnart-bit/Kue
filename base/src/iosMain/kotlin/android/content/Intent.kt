// v2026.12.30
package android.content

import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Parcelable
import java.lang.Class

/** Something to do, and what to do it with. */
open class Intent() : Parcelable {
    constructor(action: String?) : this() {
        this.action = action
    }

    constructor(action: String?, data: Uri?) : this() {
        this.action = action
        this.data = data
    }

    constructor(context: Context, kind: Class<*>) : this() {
        this.kind = kind
        component = ComponentName(context, kind)
    }

    constructor(from: Intent) : this() {
        action = from.action
        data = from.data
        type = from.type
        kind = from.kind
        component = from.component
        flags = from.flags
        from.categories?.let { categories = it.toMutableSet() }
        from.extras?.let { extras = Bundle(it) }
    }

    var action: String? = null
    var data: Uri? = null
    var type: String? = null
    var component: ComponentName? = null
    var flags: Int = 0
    var clipData: ClipData? = null
    var categories: MutableSet<String>? = null
    var extras: Bundle? = null
    var `package`: String? = null

    /** The app's own page, service or receiver this is for. */
    var kind: Class<*>? = null
        internal set

    val dataString: String?
        get() = data?.toString()

    val scheme: String?
        get() = data?.scheme

    fun setAction(to: String?): Intent = apply { action = to }

    fun setData(to: Uri?): Intent = apply { data = to }

    fun setType(to: String?): Intent = apply { type = to }

    fun setDataAndType(to: Uri?, kind: String?): Intent = apply {
        data = to
        type = kind
    }

    fun setPackage(to: String?): Intent = apply { `package` = to }

    fun setClass(context: Context, kind: Class<*>): Intent = apply {
        this.kind = kind
        component = ComponentName(context, kind)
    }

    fun setClassName(pkg: String, name: String): Intent = apply { component = ComponentName(pkg, name) }

    fun setComponent(to: ComponentName?): Intent = apply { component = to }

    fun addFlags(more: Int): Intent = apply { flags = flags or more }

    fun setFlags(to: Int): Intent = apply { flags = to }

    fun addCategory(name: String): Intent = apply { (categories ?: HashSet<String>().also { categories = it }) += name }

    fun hasCategory(name: String): Boolean = categories?.contains(name) == true

    private fun room(): Bundle = extras ?: Bundle().also { extras = it }

    fun putExtra(name: String, value: String?): Intent = apply { room().putString(name, value) }

    fun putExtra(name: String, value: CharSequence?): Intent = apply { room().putCharSequence(name, value) }

    fun putExtra(name: String, value: Int): Intent = apply { room().putInt(name, value) }

    fun putExtra(name: String, value: Long): Intent = apply { room().putLong(name, value) }

    fun putExtra(name: String, value: Float): Intent = apply { room().putFloat(name, value) }

    fun putExtra(name: String, value: Double): Intent = apply { room().putDouble(name, value) }

    fun putExtra(name: String, value: Boolean): Intent = apply { room().putBoolean(name, value) }

    fun putExtra(name: String, value: Array<String>?): Intent = apply { room().putStringArray(name, value) }

    fun putExtra(name: String, value: IntArray?): Intent = apply { room().putIntArray(name, value) }

    fun putExtra(name: String, value: LongArray?): Intent = apply { room().putLongArray(name, value) }

    fun putExtra(name: String, value: ByteArray?): Intent = apply { room().putByteArray(name, value) }

    fun putExtra(name: String, value: Parcelable?): Intent = apply { room().putParcelable(name, value) }

    fun putExtras(more: Bundle): Intent = apply { room().putAll(more) }

    fun putStringArrayListExtra(name: String, value: ArrayList<String>?): Intent = apply {
        room().putStringArrayList(name, value)
    }

    fun putParcelableArrayListExtra(name: String, value: ArrayList<out Parcelable>?): Intent = apply {
        room().putParcelableArrayList(name, value)
    }

    fun hasExtra(name: String): Boolean = extras?.containsKey(name) == true

    fun removeExtra(name: String) {
        extras?.remove(name)
    }

    fun getStringExtra(name: String): String? = extras?.getString(name)

    fun getCharSequenceExtra(name: String): CharSequence? = extras?.getCharSequence(name)

    fun getIntExtra(name: String, other: Int): Int = extras?.getInt(name, other) ?: other

    fun getLongExtra(name: String, other: Long): Long = extras?.getLong(name, other) ?: other

    fun getFloatExtra(name: String, other: Float): Float = extras?.getFloat(name, other) ?: other

    fun getDoubleExtra(name: String, other: Double): Double = extras?.getDouble(name, other) ?: other

    fun getBooleanExtra(name: String, other: Boolean): Boolean = extras?.getBoolean(name, other) ?: other

    fun getStringArrayExtra(name: String): Array<String>? = extras?.getStringArray(name)

    fun getStringArrayListExtra(name: String): ArrayList<String>? = extras?.getStringArrayList(name)

    fun getLongArrayExtra(name: String): LongArray? = extras?.getLongArray(name)

    fun getIntArrayExtra(name: String): IntArray? = extras?.getIntArray(name)

    fun getByteArrayExtra(name: String): ByteArray? = extras?.getByteArray(name)

    fun getParcelableExtra(name: String): Parcelable? = extras?.getParcelable(name)

    fun <T : Any> getParcelableExtra(name: String, kind: Class<T>): T? = extras?.getParcelable(name, kind)

    fun <T : Parcelable> getParcelableArrayListExtra(name: String): ArrayList<T>? = extras?.getParcelableArrayList(name)

    fun <T : Any> getParcelableArrayListExtra(name: String, kind: Class<T>): ArrayList<T>? =
        extras?.getParcelableArrayList(name, kind)

    fun resolveActivity(manager: PackageManager): ComponentName? = component

    override fun toString(): String = "Intent { act=$action dat=$data typ=$type cmp=$component }"

    companion object {
        const val ACTION_MAIN = "android.intent.action.MAIN"
        const val ACTION_VIEW = "android.intent.action.VIEW"
        const val ACTION_EDIT = "android.intent.action.EDIT"
        const val ACTION_INSERT = "android.intent.action.INSERT"
        const val ACTION_DELETE = "android.intent.action.DELETE"
        const val ACTION_PICK = "android.intent.action.PICK"
        const val ACTION_SEND = "android.intent.action.SEND"
        const val ACTION_SENDTO = "android.intent.action.SENDTO"
        const val ACTION_SEND_MULTIPLE = "android.intent.action.SEND_MULTIPLE"
        const val ACTION_DIAL = "android.intent.action.DIAL"
        const val ACTION_CALL = "android.intent.action.CALL"
        const val ACTION_SEARCH = "android.intent.action.SEARCH"
        const val ACTION_WEB_SEARCH = "android.intent.action.WEB_SEARCH"
        const val ACTION_ASSIST = "android.intent.action.ASSIST"
        const val ACTION_ATTACH_DATA = "android.intent.action.ATTACH_DATA"
        const val ACTION_CHOOSER = "android.intent.action.CHOOSER"
        const val ACTION_GET_CONTENT = "android.intent.action.GET_CONTENT"
        const val ACTION_OPEN_DOCUMENT = "android.intent.action.OPEN_DOCUMENT"
        const val ACTION_CREATE_DOCUMENT = "android.intent.action.CREATE_DOCUMENT"
        const val ACTION_OPEN_DOCUMENT_TREE = "android.intent.action.OPEN_DOCUMENT_TREE"
        const val ACTION_BOOT_COMPLETED = "android.intent.action.BOOT_COMPLETED"
        const val ACTION_MY_PACKAGE_REPLACED = "android.intent.action.MY_PACKAGE_REPLACED"
        const val ACTION_SCREEN_ON = "android.intent.action.SCREEN_ON"
        const val ACTION_SCREEN_OFF = "android.intent.action.SCREEN_OFF"
        const val ACTION_USER_PRESENT = "android.intent.action.USER_PRESENT"
        const val ACTION_TIME_CHANGED = "android.intent.action.TIME_SET"
        const val ACTION_DATE_CHANGED = "android.intent.action.DATE_CHANGED"
        const val ACTION_TIMEZONE_CHANGED = "android.intent.action.TIMEZONE_CHANGED"
        const val ACTION_BATTERY_CHANGED = "android.intent.action.BATTERY_CHANGED"
        const val ACTION_POWER_USAGE_SUMMARY = "android.intent.action.POWER_USAGE_SUMMARY"
        const val ACTION_SET_WALLPAPER = "android.intent.action.SET_WALLPAPER"
        const val ACTION_VOICE_COMMAND = "android.intent.action.VOICE_COMMAND"
        const val ACTION_TIME_TICK = "android.intent.action.TIME_TICK"
        const val CATEGORY_DEFAULT = "android.intent.category.DEFAULT"
        const val CATEGORY_LAUNCHER = "android.intent.category.LAUNCHER"
        const val CATEGORY_HOME = "android.intent.category.HOME"
        const val CATEGORY_BROWSABLE = "android.intent.category.BROWSABLE"
        const val CATEGORY_OPENABLE = "android.intent.category.OPENABLE"
        const val CATEGORY_LEANBACK_LAUNCHER = "android.intent.category.LEANBACK_LAUNCHER"
        const val CATEGORY_APP_BROWSER = "android.intent.category.APP_BROWSER"
        const val CATEGORY_APP_CALCULATOR = "android.intent.category.APP_CALCULATOR"
        const val CATEGORY_APP_CALENDAR = "android.intent.category.APP_CALENDAR"
        const val CATEGORY_APP_CONTACTS = "android.intent.category.APP_CONTACTS"
        const val CATEGORY_APP_EMAIL = "android.intent.category.APP_EMAIL"
        const val CATEGORY_APP_GALLERY = "android.intent.category.APP_GALLERY"
        const val CATEGORY_APP_MAPS = "android.intent.category.APP_MAPS"
        const val CATEGORY_APP_MARKET = "android.intent.category.APP_MARKET"
        const val CATEGORY_APP_MESSAGING = "android.intent.category.APP_MESSAGING"
        const val CATEGORY_APP_MUSIC = "android.intent.category.APP_MUSIC"
        const val EXTRA_TEXT = "android.intent.extra.TEXT"
        const val EXTRA_HTML_TEXT = "android.intent.extra.HTML_TEXT"
        const val EXTRA_SUBJECT = "android.intent.extra.SUBJECT"
        const val EXTRA_TITLE = "android.intent.extra.TITLE"
        const val EXTRA_STREAM = "android.intent.extra.STREAM"
        const val EXTRA_EMAIL = "android.intent.extra.EMAIL"
        const val EXTRA_CC = "android.intent.extra.CC"
        const val EXTRA_INTENT = "android.intent.extra.INTENT"
        const val EXTRA_MIME_TYPES = "android.intent.extra.MIME_TYPES"
        const val EXTRA_ALLOW_MULTIPLE = "android.intent.extra.ALLOW_MULTIPLE"
        const val FLAG_ACTIVITY_NEW_TASK = 0x10000000
        const val FLAG_ACTIVITY_SINGLE_TOP = 0x20000000
        const val FLAG_ACTIVITY_CLEAR_TOP = 0x04000000
        const val FLAG_ACTIVITY_CLEAR_TASK = 0x00008000
        const val FLAG_ACTIVITY_REORDER_TO_FRONT = 0x00020000
        const val FLAG_ACTIVITY_RESET_TASK_IF_NEEDED = 0x00200000
        const val FLAG_ACTIVITY_NO_ANIMATION = 0x00010000
        const val FLAG_ACTIVITY_NO_HISTORY = 0x40000000
        const val FLAG_ACTIVITY_NO_USER_ACTION = 0x00040000
        const val FLAG_ACTIVITY_NEW_DOCUMENT = 0x00080000
        const val FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY = 0x00100000
        const val FLAG_ACTIVITY_MULTIPLE_TASK = 0x08000000
        const val FLAG_GRANT_READ_URI_PERMISSION = 1
        const val FLAG_GRANT_WRITE_URI_PERMISSION = 2
        const val FLAG_GRANT_PERSISTABLE_URI_PERMISSION = 64
        const val FLAG_GRANT_PREFIX_URI_PERMISSION = 128
        const val FLAG_RECEIVER_FOREGROUND = 0x10000000

        fun makeMainSelectorActivity(action: String, category: String): Intent = Intent(action).addCategory(category)

        fun createChooser(of: Intent, title: CharSequence?): Intent = Intent(ACTION_CHOOSER).putExtra(EXTRA_INTENT, of)
    }
}
