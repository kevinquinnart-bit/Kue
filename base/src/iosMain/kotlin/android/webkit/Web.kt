// v2026.12.30
package android.webkit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import com.google.gson.JsonPrimitive
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.cValue
import kotlinx.cinterop.useContents
import kotlinx.coroutines.suspendCancellableCoroutine
import kue.base.Base64Text
import kue.base.Phone
import kue.base.Res
import platform.Foundation.NSError
import platform.Foundation.NSJSONSerialization
import platform.Foundation.NSNumber
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDefaults
import platform.Foundation.create
import platform.Foundation.setValue
import platform.UIKit.UIColor
import platform.UIKit.UIScreen
import platform.UIKit.UIView
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKNavigationTypeLinkActivated
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKSnapshotConfiguration
import platform.WebKit.WKUserContentController
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.darwin.NSObject

@Retention(AnnotationRetention.SOURCE) annotation class JavascriptInterface

fun interface ValueCallback<T> {
    fun onReceiveValue(value: T)
}

/** What a page's own script may call: one word of the app's, and what it does with what it is given. */
class PageDoor(val word: String, val told: (List<String>) -> Unit)

class WebResourceRequest internal constructor(val url: Uri, val isForMainFrame: Boolean, val hasGesture: Boolean)

class WebResourceError internal constructor(val errorCode: Int, val description: CharSequence)

class WebResourceResponse internal constructor(val statusCode: Int, val mimeType: String?)

class RenderProcessGoneDetail internal constructor(private val crashed: Boolean) {
    fun didCrash(): Boolean = crashed
}

class ConsoleMessage internal constructor(private val words: String, private val level: MessageLevel) {
    enum class MessageLevel {
        TIP,
        LOG,
        WARNING,
        ERROR,
        DEBUG,
    }

    fun message(): String = words

    fun messageLevel(): MessageLevel = level

    fun lineNumber(): Int = 0

    fun sourceId(): String = ""
}

open class WebViewClient {
    open fun onPageStarted(view: WebView, url: String?, icon: Any?) {}

    open fun onPageFinished(view: WebView, url: String?) {}

    open fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = false

    open fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {}

    open fun onReceivedHttpError(view: WebView, request: WebResourceRequest, answer: WebResourceResponse) {}

    open fun onRenderProcessGone(view: WebView, how: RenderProcessGoneDetail): Boolean = false
}

open class WebChromeClient {
    open fun onProgressChanged(view: WebView, progress: Int) {}

    open fun onConsoleMessage(message: ConsoleMessage): Boolean = false
}

class WebSettings internal constructor() {
    var javaScriptEnabled = false
    var allowFileAccess = true
    var allowFileAccessFromFileURLs = false
    var allowUniversalAccessFromFileURLs = false
    var builtInZoomControls = false
    var displayZoomControls = false
    var loadWithOverviewMode = false
    var useWideViewPort = false
    var blockNetworkImage = false
    var blockNetworkLoads = false
    var domStorageEnabled = false
    var textZoom = 100
    var userAgentString: String? = null
    var cacheMode = 0
    var mediaPlaybackRequiresUserGesture = true
    var defaultTextEncodingName = "utf-8"
    var mixedContentMode = 0

    fun setSupportZoom(on: Boolean) {}
}

/** A web page, shown by the iPhone's own web view. */
open class WebView(context: Context) : View(context) {
    private val door = Door()
    private val way = WKWebViewConfiguration()
    private val web: Page
    private val ears = Ears()
    val settings = WebSettings()
    var webViewClient = WebViewClient()
    var webChromeClient: WebChromeClient? = null

    override val native: UIView
        get() = web

    /** The address asked for last, as it was asked, until the page goes somewhere else by itself. */
    var url: String? = null
        private set

    val title: String?
        get() = web.title

    val scrollY: Int
        get() = 0

    init {
        way.userContentController.addScriptMessageHandler(door, "kue")
        way.preferences.setValue(true, "allowFileAccessFromFileURLs")
        web = Page(way) { wide, tall -> laidOut(wide, tall) }
        web.navigationDelegate = ears
        web.opaque = false
        web.backgroundColor = UIColor.clearColor
        web.scrollView.backgroundColor = UIColor.clearColor
    }

    fun loadUrl(address: String) {
        url = address
        if (address == "about:blank") {
            seen = false
            web.loadHTMLString("", null)
            return
        }
        val at = NSURL.URLWithString(address) ?: return
        if (!at.fileURL) {
            seen = false
            web.loadRequest(NSURLRequest(at))
            return
        }
        if (!settings.useWideViewPort) fit()
        // A book's page reads its pictures from the folders beside it.
        val room = NSURL.fileURLWithPath(Phone.app.cacheDir.path)
        val inside = at.path?.startsWith(Phone.app.cacheDir.path) == true
        web.loadFileURL(at, if (inside) room else at.URLByDeletingLastPathComponent ?: at)
        seen = false
        look(++loads, address.substringAfterLast('/'))
    }

    private var fitted = false

    /** A page is laid out as wide as the view, as on Android; left alone, an iPhone takes it to be a computer's. */
    private fun fit() {
        if (fitted) return
        fitted = true
        val script =
            "(function(){var r=document.head||document.documentElement;" +
                "if(!r||document.querySelector('meta[name=viewport]'))return;" +
                "var m=document.createElementNS('http://www.w3.org/1999/xhtml','meta');m.setAttribute('name','viewport');" +
                "m.setAttribute('content','width=device-width, initial-scale=1');r.appendChild(m)})()"
        way.userContentController.addUserScript(
            WKUserScript(script, WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentEnd, true)
        )
    }

    private var loads = 0

    /** The end of this load has been told of, before the iPhone said it. */
    private var seen = false

    /** Asks load [mine] of a file, whose name ends so, whether it is there yet: the iPhone doesn't always say. */
    private fun look(mine: Int, name: String) {
        Handler(Looper.getMainLooper()).postDelayed({
            if (mine == loads && !seen)
                web.evaluateJavaScript("document.readyState+' '+location.href") { out, _ ->
                    val now = out?.toString().orEmpty()
                    if (mine != loads || seen) return@evaluateJavaScript
                    if (now.startsWith("complete") && now.endsWith(name)) {
                        told("seen: $name")
                        seen = true
                        webViewClient.onPageFinished(this, url)
                    } else look(mine, name)
                }
        }, 200)
    }

    fun loadUrl(address: String, headers: Map<String, String>) = loadUrl(address)

    fun loadData(html: String, kind: String?, encoding: String?) = loadDataWithBaseURL(null, html, kind, encoding, null)

    fun loadDataWithBaseURL(base: String?, html: String, kind: String?, encoding: String?, history: String?) {
        url = base ?: "about:blank"
        val head = StringBuilder()
        if (!Regex("(?i)<meta[^>]+viewport").containsMatchIn(html))
            head.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
        if (settings.blockNetworkLoads)
            head.append(
                "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; " +
                    "style-src 'unsafe-inline' data:; " +
                    "img-src data: cid:; font-src data:\">"
            )
        val at = Regex("(?i)<head[^>]*>").find(html)?.range?.last
        val whole =
            if (at == null) head.toString() + html else html.substring(0, at + 1) + head + html.substring(at + 1)
        seen = false
        web.loadHTMLString(own(whole), base?.let { NSURL.URLWithString(it) })
    }

    /** The app's own fonts, which a page here can't reach by an address, are written into it. */
    private fun own(text: String): String =
        Regex("file:///android_res/font/(\\w+)\\.ttf").replace(text) { m ->
            val id =
                Res.fonts.entries.firstOrNull { it.value == m.groupValues[1] + ".ttf" }?.key ?: return@replace m.value
            "data:font/ttf;base64," + Base64Text.encode(Res.font(id), false, true)
        }

    fun evaluateJavascript(script: String, then: ValueCallback<String>?) {
        web.evaluateJavaScript(own(script)) { out, wrong ->
            if (wrong != null) told("a script: " + (wrong.userInfo["WKJavaScriptExceptionMessage"] ?: wrong.localizedDescription))
            then?.onReceiveValue(json(out))
        }
    }

    private fun json(what: Any?): String =
        when (what) {
            null -> "null"
            is String -> JsonPrimitive(what).toString()
            is Boolean -> what.toString()
            is Number -> what.toString().removeSuffix(".0")
            is NSNumber -> what.stringValue
            is Map<*, *>,
            is List<*> ->
                NSJSONSerialization.dataWithJSONObject(what, 0u, null)?.let {
                    NSString.create(it, NSUTF8StringEncoding)?.toString()
                } ?: "null"
            else -> JsonPrimitive(what.toString()).toString()
        }

    /** The page's script can call [name].word(...) for the word this door has. */
    fun addJavascriptInterface(on: List<PageDoor>, name: String) = on.forEach { addJavascriptInterface(it, name) }

    fun addJavascriptInterface(on: PageDoor, name: String) {
        door.ways["$name.${on.word}"] = on.told
        val script =
            "window.$name=window.$name||{};" +
                "window.$name.${on.word}=function(){window.webkit.messageHandlers.kue.postMessage(" +
                "['$name.${on.word}'].concat(Array.prototype.map.call(arguments,String)))};"
        way.userContentController.addUserScript(
            WKUserScript(script, WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart, true)
        )
    }

    fun setBackgroundColor(colour: Int) {
        val c =
            UIColor(
                red = ((colour shr 16) and 255) / 255.0,
                green = ((colour shr 8) and 255) / 255.0,
                blue = (colour and 255) / 255.0,
                alpha = (colour ushr 24) / 255.0,
            )
        web.backgroundColor = c
        web.scrollView.backgroundColor = c
    }

    fun canGoBack(): Boolean = web.canGoBack

    fun goBack() {
        web.goBack()
    }

    fun reload() {
        web.reload()
    }

    fun stopLoading() = web.stopLoading()

    fun onPause() {}

    fun onResume() {}

    fun clearCache(all: Boolean) {}

    fun clearHistory() {}

    fun destroy() {
        seen = true
        web.stopLoading()
        web.navigationDelegate = null
        way.userContentController.removeScriptMessageHandlerForName("kue")
    }

    override var isHorizontalScrollBarEnabled: Boolean
        get() = web.scrollView.showsHorizontalScrollIndicator
        set(on) {
            web.scrollView.showsHorizontalScrollIndicator = on
        }

    override var isVerticalScrollBarEnabled: Boolean
        get() = web.scrollView.showsVerticalScrollIndicator
        set(on) {
            web.scrollView.showsVerticalScrollIndicator = on
        }

    /** Words picked out bring up no menu of the phone's: the page has its own. */
    var quiet: Boolean
        get() = web.quiet
        set(on) {
            web.quiet = on
        }

    /** Whether a finger scrolls it. */
    var scrolls: Boolean
        get() = web.scrollView.scrollEnabled
        set(on) {
            web.scrollView.scrollEnabled = on
        }

    abstract class VisualStateCallback {
        abstract fun onComplete(requestId: Long)
    }

    /** Tells [then] once the page has done all it was asked until now. */
    fun postVisualStateCallback(id: Long, then: VisualStateCallback) =
        web.evaluateJavaScript("0") { _, _ -> then.onComplete(id) }

    /** What it shows now, as a picture. */
    suspend fun picture(): Bitmap? = suspendCancellableCoroutine { c ->
        val how = WKSnapshotConfiguration()
        how.afterScreenUpdates = true
        web.takeSnapshotWithConfiguration(how) { image, _ ->
            if (c.isActive) c.resume(image?.CGImage?.let { BitmapFactory.drawn(it) })
        }
    }

    /** The web view itself, which says when it is given a size. */
    private class Page(way: WKWebViewConfiguration, private val laid: (Int, Int) -> Unit) :
        WKWebView(cValue<platform.CoreGraphics.CGRect>(), way) {
        private var last = 0 to 0
        var quiet = false

        override fun canPerformAction(action: COpaquePointer?, withSender: Any?): Boolean =
            !quiet && super.canPerformAction(action, withSender)

        override fun layoutSubviews() {
            super.layoutSubviews()
            val by = UIScreen.mainScreen.scale
            val now = bounds.useContents { (size.width * by).roundToInt() to (size.height * by).roundToInt() }
            if (now == last) return
            last = now
            laid(now.first, now.second)
        }
    }

    private class Door : NSObject(), WKScriptMessageHandlerProtocol {
        val ways = HashMap<String, (List<String>) -> Unit>()

        override fun userContentController(
            userContentController: WKUserContentController,
            didReceiveScriptMessage: WKScriptMessage,
        ) {
            val said = (didReceiveScriptMessage.body as? List<*>)?.map { it.toString() } ?: return
            told("said: " + said.joinToString(" ").take(160))
            ways[said.firstOrNull()]?.invoke(said.drop(1))
        }
    }

    private inner class Ears : NSObject(), WKNavigationDelegateProtocol {
        override fun webView(
            webView: WKWebView,
            decidePolicyForNavigationAction: WKNavigationAction,
            decisionHandler: (WKNavigationActionPolicy) -> Unit,
        ) {
            val to = decidePolicyForNavigationAction.request.URL?.absoluteString ?: ""
            val tapped = decidePolicyForNavigationAction.navigationType == WKNavigationTypeLinkActivated
            val main = decidePolicyForNavigationAction.targetFrame?.mainFrame ?: true
            val taken =
                tapped &&
                    webViewClient.shouldOverrideUrlLoading(this@WebView, WebResourceRequest(Uri.parse(to), main, true))
            told("asked: " + to.substringAfterLast('/'))
            if (tapped && !taken && main) {
                url = to
                seen = false
            }
            decisionHandler(
                if (taken) WKNavigationActionPolicy.WKNavigationActionPolicyCancel
                else WKNavigationActionPolicy.WKNavigationActionPolicyAllow
            )
        }

        @ObjCSignatureOverride
        override fun webView(webView: WKWebView, didCommitNavigation: WKNavigation?) =
            told("begun: " + url?.substringAfterLast('/'))

        @ObjCSignatureOverride
        override fun webView(webView: WKWebView, didFinishNavigation: WKNavigation?) {
            val name = url.orEmpty().substringAfterLast('/')
            val there = webView.URL?.absoluteString.orEmpty()
            told("here: " + there.substringAfterLast('/'))
            // The end of a file asked for before this one says nothing of this one.
            if (seen || there.startsWith("file:") && !there.endsWith(name)) return
            seen = true
            webViewClient.onPageFinished(this@WebView, url)
        }

        @ObjCSignatureOverride
        override fun webView(webView: WKWebView, didFailNavigation: WKNavigation?, withError: NSError) =
            told("stopped: " + withError.localizedDescription)

        @ObjCSignatureOverride
        override fun webView(webView: WKWebView, didFailProvisionalNavigation: WKNavigation?, withError: NSError) {
            val asked = WebResourceRequest(Uri.parse(url.orEmpty()), true, false)
            told("not here: " + withError.localizedDescription)
            val why = WebResourceError(withError.code.toInt(), withError.localizedDescription)
            webViewClient.onReceivedError(this@WebView, asked, why)
        }

        override fun webViewWebContentProcessDidTerminate(webView: WKWebView) {
            webViewClient.onRenderProcessGone(this@WebView, RenderProcessGoneDetail(true))
        }
    }
}

/** For the checks on a simulated iPhone: what the pages are doing. */
private fun told(what: String) {
    if (NSUserDefaults.standardUserDefaults.boolForKey("kueChecks")) Log.i("KueWeb", what)
}

object CookieManager {
    fun getInstance(): CookieManager = this

    fun setAcceptCookie(on: Boolean) {}

    fun getCookie(url: String): String? = null

    fun flush() {}
}
