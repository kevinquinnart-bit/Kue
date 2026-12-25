// v2026.12.25
package art.kquinn.kuetv

import android.content.Context

/** Looking for media servers by calling to the whole Wi-Fi needs Apple's leave, so none are found for now. */
object Dlna {
    class Server(val name: String, val control: String)

    class Entry(
        val id: String,
        val title: String,
        val folder: Boolean,
        val url: String = "",
        val bytes: Long = 0,
        val minutes: Int = 0,
    )

    fun find(context: Context, seconds: Int = 3): List<Server> = emptyList()

    fun browse(server: Server, folder: String): List<Entry> = emptyList()
}
