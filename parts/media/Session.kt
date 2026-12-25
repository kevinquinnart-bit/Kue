// v2026.12.25
package androidx.media3.session

import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.IBinder
import androidx.activity.result.contract.Void
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.lang.Runnable
import kue.base.Doors
import kue.parts.media.LockScreen

data class SessionCommand(val customAction: String, val customExtras: Bundle = Bundle.EMPTY) {
    val commandCode: Int
        get() = 0
}

class SessionCommands private constructor(val commands: Set<SessionCommand>) {
    fun contains(command: SessionCommand): Boolean = commands.any { it.customAction == command.customAction }

    class Builder {
        private val all = LinkedHashSet<SessionCommand>()

        fun add(command: SessionCommand): Builder = apply { all += command }

        fun addSessionCommands(commands: Collection<SessionCommand>): Builder = apply { all += commands }

        fun build(): SessionCommands = SessionCommands(all.toSet())
    }

    companion object {
        val EMPTY = Builder().build()
    }
}

class SessionResult(val resultCode: Int, val extras: Bundle = Bundle.EMPTY) {
    companion object {
        const val RESULT_SUCCESS = 0
        const val RESULT_ERROR_UNKNOWN = -1
        const val RESULT_ERROR_NOT_SUPPORTED = -6
    }
}

class LibraryResult<V> private constructor(val resultCode: Int, val value: V?) {
    companion object {
        const val RESULT_SUCCESS = 0
        const val RESULT_ERROR_UNKNOWN = -1
        const val RESULT_ERROR_BAD_VALUE = -3
        const val RESULT_ERROR_NOT_SUPPORTED = -6

        fun ofItem(item: MediaItem, params: MediaLibraryService.LibraryParams?): LibraryResult<MediaItem> =
            LibraryResult(RESULT_SUCCESS, item)

        fun ofItemList(
            items: List<MediaItem>,
            params: MediaLibraryService.LibraryParams?,
        ): LibraryResult<ImmutableList<MediaItem>> = LibraryResult(RESULT_SUCCESS, ImmutableList.copyOf(items))

        fun <V> ofError(code: Int): LibraryResult<V> = LibraryResult(code, null)

        fun ofVoid(): LibraryResult<Void> = LibraryResult(RESULT_SUCCESS, null)
    }
}

class CommandButton private constructor(val displayName: CharSequence, val sessionCommand: SessionCommand?) {
    class Builder(icon: Int = ICON_UNDEFINED) {
        private var name: CharSequence = ""
        private var command: SessionCommand? = null

        fun setCustomIconResId(to: Int): Builder = this

        fun setIconResId(to: Int): Builder = this

        fun setDisplayName(to: CharSequence): Builder = apply { name = to }

        fun setSessionCommand(to: SessionCommand): Builder = apply { command = to }

        fun setEnabled(to: Boolean): Builder = this

        fun build(): CommandButton = CommandButton(name, command)
    }

    companion object {
        const val ICON_UNDEFINED = 0
    }
}

class SessionToken(internal val context: Context, internal val of: ComponentName)

/** The screens' line to the player. In an iPhone app both are in the one place, so it goes straight through. */
class MediaController private constructor(private val session: MediaSession) : Player by session.player {
    private val passed = HashMap<Player.Listener, Player.Listener>()

    val isConnected: Boolean
        get() = true

    override fun addListener(l: Player.Listener) {
        val by =
            object : Player.Listener by l {
                override fun onEvents(player: Player, events: Player.Events) = l.onEvents(this@MediaController, events)
            }
        passed[l] = by
        session.player.addListener(by)
    }

    override fun removeListener(l: Player.Listener) {
        passed.remove(l)?.let { session.player.removeListener(it) }
    }

    fun sendCustomCommand(command: SessionCommand, args: Bundle): ListenableFuture<SessionResult> =
        session.callback.onCustomCommand(session, session.own, command, args)

    /** The player belongs to its service: only the listening ends. */
    override fun release() {
        for (l in passed.values) session.player.removeListener(l)
        passed.clear()
    }

    interface Listener {
        fun onDisconnected(controller: MediaController) {}
    }

    class Builder(context: Context, private val token: SessionToken) {
        private var told: Listener? = null

        fun setListener(to: Listener): Builder = apply { told = to }

        fun buildAsync(): ListenableFuture<MediaController> {
            val service = Doors.started(token.of.className) as? MediaSessionService
            val session =
                service?.let { it.onGetSession(MediaSession.ControllerInfo(it.packageName)) }
                    ?: return Futures.immediateFailedFuture(IllegalStateException("no player to talk to"))
            val made = MediaController(session)
            told?.let { l -> session.closing += Runnable { l.onDisconnected(made) } }
            return Futures.immediateFuture(made)
        }
    }

    companion object {
        fun releaseFuture(future: ListenableFuture<MediaController>) {}
    }
}

/** A player with its place on the lock screen and in Control Centre. */
open class MediaSession
internal constructor(context: Context, val player: Player, internal val callback: Callback, val id: String) {
    internal val own = ControllerInfo(context.packageName)
    internal val closing = ArrayList<Runnable>()
    private val lock = LockScreen(player)

    fun isMediaNotificationController(who: ControllerInfo): Boolean = false

    fun setCustomLayout(to: List<CommandButton>) {}

    fun release() {
        lock.close()
        for (c in closing.toList()) c.run()
        closing.clear()
    }

    class ControllerInfo internal constructor(val packageName: String)

    class MediaItemsWithStartPosition(val mediaItems: List<MediaItem>, val startIndex: Int, val startPositionMs: Long)

    class ConnectionResult private constructor(val availableSessionCommands: SessionCommands) {
        class AcceptedResultBuilder(session: MediaSession) {
            private var commands = SessionCommands.EMPTY

            fun setAvailableSessionCommands(to: SessionCommands): AcceptedResultBuilder = apply { commands = to }

            fun setAvailablePlayerCommands(to: Any): AcceptedResultBuilder = this

            fun build(): ConnectionResult = ConnectionResult(commands)
        }

        companion object {
            val DEFAULT_SESSION_COMMANDS = SessionCommands.EMPTY
            val DEFAULT_SESSION_AND_LIBRARY_COMMANDS = SessionCommands.EMPTY
            val DEFAULT_PLAYER_COMMANDS = Any()
        }
    }

    interface Callback {
        fun onConnect(session: MediaSession, controller: ControllerInfo): ConnectionResult =
            ConnectionResult.AcceptedResultBuilder(session).build()

        fun onCustomCommand(
            session: MediaSession,
            controller: ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> =
            Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))

        fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(mediaItems)

        fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaItemsWithStartPosition> =
            Futures.immediateFuture(MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs))
    }

    class Builder(private val context: Context, private val player: Player) {
        private var callback: Callback = object : Callback {}
        private var id = ""

        fun setCallback(to: Callback): Builder = apply { callback = to }

        fun setId(to: String): Builder = apply { id = to }

        fun setSessionActivity(to: PendingIntent): Builder = this

        fun build(): MediaSession = MediaSession(context, player, callback, id)
    }
}

abstract class MediaSessionService : Service() {
    abstract fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession?

    open fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {}

    fun setListener(to: Listener) {}

    override fun onBind(intent: Intent?): IBinder? = null

    open fun onTaskRemoved(rootIntent: Intent?) {}

    fun pauseAllPlayersAndStopSelf() {
        onGetSession(MediaSession.ControllerInfo(packageName))?.player?.pause()
        stopSelf()
    }

    interface Listener {
        fun onForegroundServiceStartNotAllowedException() {}
    }
}

abstract class MediaLibraryService : MediaSessionService() {
    abstract override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession?

    class LibraryParams(val extras: Bundle = Bundle.EMPTY)

    class MediaLibrarySession internal constructor(context: Context, player: Player, callback: Callback) :
        MediaSession(context, player, callback, "") {
        fun notifySearchResultChanged(who: ControllerInfo, query: String, count: Int, params: LibraryParams?) {}

        interface Callback : MediaSession.Callback {
            fun onGetLibraryRoot(
                session: MediaLibrarySession,
                browser: ControllerInfo,
                params: LibraryParams?,
            ): ListenableFuture<LibraryResult<MediaItem>> = refused()

            fun onGetItem(
                session: MediaLibrarySession,
                browser: ControllerInfo,
                mediaId: String,
            ): ListenableFuture<LibraryResult<MediaItem>> = refused()

            fun onGetChildren(
                session: MediaLibrarySession,
                browser: ControllerInfo,
                parentId: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?,
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = refused()

            fun onSearch(
                session: MediaLibrarySession,
                browser: ControllerInfo,
                query: String,
                params: LibraryParams?,
            ): ListenableFuture<LibraryResult<Void>> = refused()

            fun onGetSearchResult(
                session: MediaLibrarySession,
                browser: ControllerInfo,
                query: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?,
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = refused()

            private fun <T> refused(): ListenableFuture<LibraryResult<T>> =
                Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_NOT_SUPPORTED))
        }

        class Builder(private val context: Context, private val player: Player, private val callback: Callback) {
            fun setSessionActivity(to: PendingIntent): Builder = this

            fun setId(to: String): Builder = this

            fun build(): MediaLibrarySession = MediaLibrarySession(context, player, callback)
        }
    }
}

object DefaultMediaNotificationProvider {
    const val DEFAULT_NOTIFICATION_ID = 1001
    const val DEFAULT_CHANNEL_ID = "default_channel_id"
}
