// v2026.12.25
package java.util.logging

class Level private constructor(val name: String) {
    companion object {
        val OFF = Level("OFF")
        val SEVERE = Level("SEVERE")
        val WARNING = Level("WARNING")
        val INFO = Level("INFO")
        val FINE = Level("FINE")
        val ALL = Level("ALL")
    }
}

class Logger private constructor(val name: String) {
    var level: Level? = null

    companion object {
        fun getLogger(name: String): Logger = Logger(name)
    }
}
