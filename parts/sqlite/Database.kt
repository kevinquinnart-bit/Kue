// v2026.12.25
package android.database.sqlite

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.database.SQLException
import java.io.Closeable
import java.io.File
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.COpaquePointerVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.Foundation.NSRecursiveLock

open class SQLiteException(message: String? = null) : SQLException(message)

/** A database in one file. */
class SQLiteDatabase internal constructor(private var db: COpaquePointer?, val path: String) : Closeable {
    /** Held from the start of a change to its end, so two threads' changes can't get mixed. */
    private val gate = NSRecursiveLock()
    private val good = ArrayList<Boolean>()

    private inline fun <T> alone(work: () -> T): T {
        gate.lock()
        try {
            return work()
        } finally {
            gate.unlock()
        }
    }

    private fun fail(what: String): Nothing =
        throw SQLiteException((Lite.wrong(db)?.toKString() ?: "unknown") + " (" + what.take(120) + ")")

    private fun <T> asked(words: String, with: Array<out Any?>?, then: (COpaquePointer?) -> T): T = alone {
        memScoped {
            val held = alloc<COpaquePointerVar>()
            if (Lite.ready(db, words.cstr.ptr, held.ptr) != 0) fail(words)
            val q = held.value
            try {
                with?.forEachIndexed { i, v -> if (put(q, i + 1, v) != 0) fail(words) }
                then(q)
            } finally {
                Lite.end(q)
            }
        }
    }

    private fun put(q: COpaquePointer?, at: Int, v: Any?): Int =
        when (v) {
            null -> Lite.putNothing(q, at)
            is Boolean -> Lite.put(q, at, if (v) 1L else 0L)
            is Double,
            is Float -> Lite.put(q, at, (v as Number).toDouble())
            is Number -> Lite.put(q, at, v.toLong())
            is ByteArray ->
                if (v.isEmpty()) Lite.putBytes(q, at, null, 0)
                else v.usePinned { Lite.putBytes(q, at, it.addressOf(0), v.size) }
            else -> {
                val b = v.toString().encodeToByteArray()
                // One more than the words, so that no words at all still have a place.
                b.copyOf(b.size + 1).usePinned { Lite.put(q, at, it.addressOf(0), b.size) }
            }
        }

    private fun value(q: COpaquePointer?, column: Int): Any? {
        fun raw(): ByteArray {
            val at = Lite.bytes(q, column)
            val n = Lite.long(q, column)
            return if (at == null || n == 0) ByteArray(0) else at.reinterpret<ByteVar>().readBytes(n)
        }
        return when (Lite.kind(q, column)) {
            1 -> Lite.whole(q, column)
            2 -> Lite.part(q, column)
            3 -> raw().decodeToString()
            4 -> raw()
            else -> null
        }
    }

    fun execSQL(words: String) = execSQL(words, emptyArray())

    fun execSQL(words: String, with: Array<out Any?>) {
        asked(words, with) { q ->
            var said = Lite.step(q)
            while (said == Lite.ROW) said = Lite.step(q)
            if (said != Lite.DONE) fail(words)
        }
    }

    fun rawQuery(words: String, with: Array<String>?): Cursor =
        asked(words, with) { q ->
            val names = Array(Lite.columns(q)) { Lite.called(q, it)?.toKString().orEmpty() }
            val out = MatrixCursor(names)
            var said = Lite.step(q)
            while (said == Lite.ROW) {
                out.addRow(Array(names.size) { value(q, it) })
                said = Lite.step(q)
            }
            if (said != Lite.DONE) fail(words)
            out
        }

    fun query(
        table: String,
        columns: Array<String>?,
        where: String?,
        with: Array<String>?,
        groupBy: String?,
        having: String?,
        orderBy: String?,
        limit: String? = null,
    ): Cursor =
        rawQuery(
            "SELECT " +
                (columns?.joinToString(", ") ?: "*") +
                " FROM " +
                table +
                (where?.let { " WHERE $it" } ?: "") +
                (groupBy?.let { " GROUP BY $it" } ?: "") +
                (having?.let { " HAVING $it" } ?: "") +
                (orderBy?.let { " ORDER BY $it" } ?: "") +
                (limit?.let { " LIMIT $it" } ?: ""),
            with,
        )

    /** Puts a row in and gives back its number, or -1 when it couldn't be. */
    fun insert(table: String, empty: String?, row: ContentValues): Long =
        try {
            insertWithOnConflict(table, empty, row, CONFLICT_NONE)
        } catch (e: SQLiteException) {
            -1
        }

    fun insertOrThrow(table: String, empty: String?, row: ContentValues): Long =
        insertWithOnConflict(table, empty, row, CONFLICT_NONE)

    fun replace(table: String, empty: String?, row: ContentValues): Long =
        insertWithOnConflict(table, empty, row, CONFLICT_REPLACE)

    fun insertWithOnConflict(table: String, empty: String?, row: ContentValues, clash: Int): Long = alone {
        val names = row.keySet().toList()
        val how = CLASHES[clash]
        execSQL(
            "INSERT$how INTO $table (" +
                names.joinToString(", ") +
                ") VALUES (" +
                names.joinToString(", ") { "?" } +
                ")",
            Array(names.size) { row.get(names[it]) },
        )
        if (Lite.changed(db) == 0) -1 else Lite.lastRow(db)
    }

    fun update(table: String, row: ContentValues, where: String?, with: Array<String>?): Int = alone {
        val names = row.keySet().toList()
        execSQL(
            "UPDATE $table SET " + names.joinToString(", ") { "$it=?" } + (where?.let { " WHERE $it" } ?: ""),
            Array<Any?>(names.size) { row.get(names[it]) } + with.orEmpty(),
        )
        Lite.changed(db)
    }

    fun delete(table: String, where: String?, with: Array<String>?): Int = alone {
        execSQL("DELETE FROM $table" + (where?.let { " WHERE $it" } ?: ""), with.orEmpty())
        Lite.changed(db)
    }

    fun beginTransaction() {
        gate.lock()
        if (good.isEmpty()) execSQL("BEGIN IMMEDIATE")
        good += false
    }

    fun setTransactionSuccessful() {
        good[good.size - 1] = true
    }

    fun endTransaction() {
        try {
            val well = good.removeAt(good.size - 1)
            if (good.isEmpty()) execSQL(if (well) "COMMIT" else "ROLLBACK")
            // One inside another that went wrong spoils the whole.
            else if (!well) good[0] = false
        } finally {
            gate.unlock()
        }
    }

    fun inTransaction(): Boolean = good.isNotEmpty()

    var version: Int
        get() = rawQuery("PRAGMA user_version", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        set(to) = execSQL("PRAGMA user_version = $to")

    val isOpen: Boolean
        get() = db != null

    override fun close() = alone {
        db?.let { Lite.close(it) }
        db = null
    }

    companion object {
        const val CONFLICT_NONE = 0
        const val CONFLICT_ROLLBACK = 1
        const val CONFLICT_ABORT = 2
        const val CONFLICT_FAIL = 3
        const val CONFLICT_IGNORE = 4
        const val CONFLICT_REPLACE = 5
        private val CLASHES = listOf("", " OR ROLLBACK", " OR ABORT", " OR FAIL", " OR IGNORE", " OR REPLACE")

        fun openOrCreateDatabase(file: File, factory: Any?): SQLiteDatabase = openOrCreateDatabase(file.path, factory)

        fun openOrCreateDatabase(path: String, factory: Any?): SQLiteDatabase = memScoped {
            val held = alloc<COpaquePointerVar>()
            val said = Lite.open(path.cstr.ptr, held.ptr, Lite.READ_WRITE_MAKE_ONE_AT_A_TIME)
            if (said != 0) {
                val why = Lite.wrong(held.value)?.toKString()
                Lite.close(held.value)
                throw SQLiteException("$path: $why")
            }
            SQLiteDatabase(held.value, path)
        }
    }
}

/** Makes a database the first time and brings an older one up to date. */
abstract class SQLiteOpenHelper(
    private val context: Context,
    private val name: String?,
    factory: Any?,
    private val version: Int,
) : Closeable {
    private val gate = NSRecursiveLock()
    private var held: SQLiteDatabase? = null

    val writableDatabase: SQLiteDatabase
        get() {
            gate.lock()
            try {
                held
                    ?.takeIf { it.isOpen }
                    ?.let {
                        return it
                    }
                val path = name?.let { context.getDatabasePath(it).apply { parentFile?.mkdirs() }.path } ?: ":memory:"
                val db = SQLiteDatabase.openOrCreateDatabase(path, null)
                onConfigure(db)
                val was = db.version
                if (was != version) {
                    db.beginTransaction()
                    try {
                        if (was == 0) onCreate(db)
                        else if (was < version) onUpgrade(db, was, version) else onDowngrade(db, was, version)
                        db.version = version
                        db.setTransactionSuccessful()
                    } finally {
                        db.endTransaction()
                    }
                }
                onOpen(db)
                held = db
                return db
            } finally {
                gate.unlock()
            }
        }

    val readableDatabase: SQLiteDatabase
        get() = writableDatabase

    abstract fun onCreate(db: SQLiteDatabase)

    abstract fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int)

    open fun onDowngrade(db: SQLiteDatabase, old: Int, new: Int) {
        throw SQLiteException("Can't downgrade database from version $old to $new")
    }

    open fun onConfigure(db: SQLiteDatabase) {}

    open fun onOpen(db: SQLiteDatabase) {}

    override fun close() {
        held?.close()
        held = null
    }
}
