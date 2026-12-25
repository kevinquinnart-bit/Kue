// v2026.12.25
package android.app

import android.util.Rational

/** A film shown small in a corner of the screen, which the iPhone's own player does by itself as the app is left. */
class PictureInPictureParams private constructor() {
    class Builder {
        fun setAspectRatio(to: Rational): Builder = this

        fun setAutoEnterEnabled(to: Boolean): Builder = this

        fun build(): PictureInPictureParams = PictureInPictureParams()
    }
}
