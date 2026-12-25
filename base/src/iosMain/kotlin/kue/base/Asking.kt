// v2026.12.25
package kue.base

import android.net.Uri
import androidx.lifecycle.Lifecycle
import platform.AuthenticationServices.ASPresentationAnchor
import platform.AuthenticationServices.ASWebAuthenticationPresentationContextProvidingProtocol
import platform.AuthenticationServices.ASWebAuthenticationSession
import platform.Foundation.NSURL
import platform.darwin.NSObject

/** A website's own sign-in page, shown by the iPhone, which hands back the address the site ends on. */
object SignInPage {
    private var held: Any? = null

    /** Opens [page] until it goes to an address beginning with [scheme]; null when the person closed it. */
    fun open(page: String, scheme: String, done: (Uri?) -> Unit) = Phone.onMain {
        val session =
            ASWebAuthenticationSession(NSURL.URLWithString(page)!!, scheme) { url, _ ->
                held = null
                val to = url?.absoluteString?.let { Uri.parse(it) }
                Phone.onMain { done(to) }
            }
        val anchor = Anchor()
        session.presentationContextProvider = anchor
        held = session to anchor
        session.start()
    }

    /** For an app that looks for its answer as it comes to the front, which a page over it doesn't make it do. */
    fun returned() = Phone.onMain {
        Phone.activity?.move(Lifecycle.Event.ON_PAUSE)
        Phone.activity?.move(Lifecycle.Event.ON_RESUME)
    }

    private class Anchor : NSObject(), ASWebAuthenticationPresentationContextProvidingProtocol {
        override fun presentationAnchorForWebAuthenticationSession(
            session: ASWebAuthenticationSession
        ): ASPresentationAnchor = Phone.page.view.window!!
    }
}
