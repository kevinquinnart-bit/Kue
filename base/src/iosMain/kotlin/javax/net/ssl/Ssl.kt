// v2026.12.25
package javax.net.ssl

import java.io.IOException

open class SSLException(message: String? = null, cause: Throwable? = null) : IOException(message, cause)

class SSLHandshakeException(message: String? = null) : SSLException(message)
