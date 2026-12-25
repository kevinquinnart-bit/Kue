// v2026.12.25
package kue.base

import android.net.Uri
import androidx.media3.datasource.DataSource

/** Android's code reads these two as if they were kept, though they are asked for. */
val DataSource.uri: Uri?
    get() = getUri()

val DataSource.responseHeaders: Map<String, List<String>>
    get() = getResponseHeaders()
