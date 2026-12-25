// v2026.12.25
package kue.parts

import kue.parts.films.FilmEngine
import kue.parts.media.Engines

/** Films and channels: the iPhone's own player for what it can read, and VLC for the rest. */
fun films() {
    Engines.maker = { way, _ -> FilmEngine(way) }
}
