// v2026.12.25
package androidx.media3.exoplayer.metadata

import android.os.Looper
import androidx.media3.exoplayer.Renderer

interface MetadataOutput

class MetadataRenderer(told: MetadataOutput, looper: Looper?) : Renderer
