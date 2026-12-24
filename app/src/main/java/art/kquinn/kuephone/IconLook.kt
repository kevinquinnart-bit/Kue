// v2026.12.24
package art.kquinn.kuephone

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** How icons look: icon packs from the Play Store and icon shapes (rounded square, circle, squircle). */
object IconLook {
    data class Pack(val pkg: String, val label: String)

    /** The ways icon packs announce themselves to home screens. */
    private val packActions =
        listOf(
            "org.adw.launcher.THEMES",
            "com.novalauncher.THEME",
            "com.teslacoilsw.launcher.THEME",
            "com.gau.go.launcherex.theme",
            "com.anddoes.launcher.THEME",
            "com.fede.launcher.THEME_ICONPACK",
        )

    val SHAPES = listOf("As the app has it", "Rounded square", "Circle", "Squircle", "Square", "Teardrop")

    /** The same shapes for drawing in the app (folders, placeholders). */
    fun composeShape(shape: Int): Shape =
        when (shape) {
            2 -> CircleShape
            3 -> RoundedCornerShape(38)
            4 -> RoundedCornerShape(6)
            5 ->
                RoundedCornerShape(
                    topStartPercent = 50,
                    topEndPercent = 50,
                    bottomEndPercent = 12,
                    bottomStartPercent = 50,
                )
            else -> RoundedCornerShape(24)
        }

    /** Every icon pack on the phone. */
    fun packs(context: Context): List<Pack> {
        val pm = context.packageManager
        return packActions
            .flatMap { a -> runCatching { pm.queryIntentActivities(Intent(a), 0) }.getOrDefault(emptyList()) }
            .map { it.activityInfo.packageName }
            .distinct()
            .map { p ->
                Pack(p, runCatching { pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString() }.getOrDefault(p))
            }
            .sortedBy { it.label.lowercase() }
    }

    private var loadedPack: String? = null
    private var packRes: Resources? = null
    private var packMap: Map<String, Int> = emptyMap()

    /** The chosen pack's picture for [component], or null (no pack chosen, or the pack doesn't cover the app). */
    fun packIcon(context: Context, component: ComponentName): Drawable? {
        val pack = Phone.iconPack ?: return null
        synchronized(this) {
            if (loadedPack != pack) load(context, pack)
        }
        val res = packRes ?: return null
        val id = packMap[component.packageName + "/" + component.className] ?: return null
        return runCatching { res.getDrawable(id, null) }.getOrNull()
    }

    /** Reads the pack's list of which picture goes with which app (its "appfilter"). */
    private fun load(context: Context, pack: String) {
        loadedPack = pack
        packRes = null
        packMap = emptyMap()
        val res = runCatching { context.packageManager.getResourcesForApplication(pack) }.getOrNull() ?: return
        packRes = res
        val map = HashMap<String, Int>()
        val parser: XmlPullParser? =
            runCatching {
                @Suppress("DiscouragedApi") val id = res.getIdentifier("appfilter", "xml", pack)
                if (id != 0) res.getXml(id) else null
            }
                .getOrNull()
                ?: runCatching {
                    XmlPullParserFactory.newInstance().newPullParser().apply {
                        setInput(res.assets.open("appfilter.xml"), "UTF-8")
                    }
                }
                    .getOrNull()
        if (parser == null) {
            Report.note("icon pack $pack has no appfilter")
            return
        }
        runCatching {
            var e = parser.eventType
            while (e != XmlPullParser.END_DOCUMENT) {
                if (e == XmlPullParser.START_TAG && parser.name == "item") {
                    val comp = parser.getAttributeValue(null, "component")
                    val drawable = parser.getAttributeValue(null, "drawable")
                    if (comp != null && drawable != null && comp.startsWith("ComponentInfo{") && comp.endsWith("}")) {
                        val inner = comp.removePrefix("ComponentInfo{").removeSuffix("}")
                        val p = inner.substringBefore('/')
                        var c = inner.substringAfter('/', "")
                        if (c.startsWith(".")) c = p + c
                        @Suppress("DiscouragedApi") val id = res.getIdentifier(drawable, "drawable", pack)
                        if (id != 0 && p.isNotEmpty() && c.isNotEmpty()) map["$p/$c"] = id
                    }
                }
                e = parser.next()
            }
        }
            .onFailure { Report.note("icon pack $pack couldn't be read: " + it.message) }
        packMap = map
        Report.note("icon pack $pack: " + map.size + " icons")
    }

    /** Forgets the loaded pack so the next icon reads the newly chosen one. */
    fun reset() =
        synchronized(this) {
            loadedPack = null
            packRes = null
            packMap = emptyMap()
        }

    /** The outline for [shape] in a square [px] across. */
    private fun outline(shape: Int, px: Int): Path {
        val s = px.toFloat()
        return Path().apply {
            when (shape) {
                2 -> addOval(RectF(0f, 0f, s, s), Path.Direction.CW)
                3 -> {
                    // A squircle: a square with very soft sides (superellipse, drawn with curves).
                    val k = s * 0.08f
                    moveTo(s / 2, 0f)
                    cubicTo(s - k, 0f, s, k, s, s / 2)
                    cubicTo(s, s - k, s - k, s, s / 2, s)
                    cubicTo(k, s, 0f, s - k, 0f, s / 2)
                    cubicTo(0f, k, k, 0f, s / 2, 0f)
                    close()
                }
                4 -> addRoundRect(RectF(0f, 0f, s, s), s * 0.06f, s * 0.06f, Path.Direction.CW)
                5 -> {
                    // A teardrop: round, with the bottom right corner nearly square.
                    val r = s / 2
                    val k = s * 0.12f
                    addRoundRect(RectF(0f, 0f, s, s), floatArrayOf(r, r, r, r, k, k, r, r), Path.Direction.CW)
                }
                else -> addRoundRect(RectF(0f, 0f, s, s), s * 0.24f, s * 0.24f, Path.Direction.CW)
            }
        }
    }

    /**
     * The icon [d] drawn in [shape]. Modern (adaptive) icons are redrawn from their two layers so the shape fits
     * properly; older icons sit on a white tile of that shape.
     */
    fun shaped(d: Drawable, px: Int, shape: Int): Bitmap {
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.clipPath(outline(shape, px))
        if (d is AdaptiveIconDrawable) {
            // The layers are 108 units across with the middle 72 shown: they reach a quarter past each edge.
            val out = px / 4
            d.background?.let {
                it.setBounds(-out, -out, px + out, px + out)
                it.draw(c)
            }
            d.foreground?.let {
                it.setBounds(-out, -out, px + out, px + out)
                it.draw(c)
            }
        } else {
            c.drawColor(Color.WHITE)
            val inset = (px * 0.12f).toInt()
            d.setBounds(inset, inset, px - inset, px - inset)
            d.draw(c)
        }
        return bmp
    }
}
