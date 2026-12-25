// v2026.12.25
package android.database.sqlite

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.COpaquePointerVar
import kotlinx.cinterop.CPointed
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.invoke
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toCPointer
import platform.posix.RTLD_NOW
import platform.posix.dlopen
import platform.posix.dlsym

private typealias Letters = CPointer<ByteVar>?

/** SQLite as the iPhone has it, each of its ways in found by name. */
internal object Lite {
    private val library = dlopen("/usr/lib/libsqlite3.dylib", RTLD_NOW) ?: dlopen(null, RTLD_NOW)

    private fun way(name: String): COpaquePointer = dlsym(library, name) ?: throw SQLiteException("no $name here")

    /** Tells SQLite to take a copy of what it is handed. */
    val COPY: COpaquePointer? = (-1L).toCPointer<CPointed>()

    const val ROW = 100
    const val DONE = 101
    const val READ_WRITE_MAKE_ONE_AT_A_TIME = 0x2 or 0x4 or 0x10000

    private val opens =
        way("sqlite3_open_v2").reinterpret<CFunction<(Letters, CPointer<COpaquePointerVar>?, Int, Letters) -> Int>>()
    private val closes = way("sqlite3_close_v2").reinterpret<CFunction<(COpaquePointer?) -> Int>>()
    private val wrong = way("sqlite3_errmsg").reinterpret<CFunction<(COpaquePointer?) -> Letters>>()
    private val readies =
        way("sqlite3_prepare_v2")
            .reinterpret<
                CFunction<
                    (
                        COpaquePointer?,
                        Letters,
                        Int,
                        CPointer<COpaquePointerVar>?,
                        CPointer<CPointerVar<ByteVar>>?,
                    ) -> Int
                >
            >()
    private val steps = way("sqlite3_step").reinterpret<CFunction<(COpaquePointer?) -> Int>>()
    private val ends = way("sqlite3_finalize").reinterpret<CFunction<(COpaquePointer?) -> Int>>()
    private val lastRow = way("sqlite3_last_insert_rowid").reinterpret<CFunction<(COpaquePointer?) -> Long>>()
    private val changed = way("sqlite3_changes").reinterpret<CFunction<(COpaquePointer?) -> Int>>()
    private val putText =
        way("sqlite3_bind_text").reinterpret<CFunction<(COpaquePointer?, Int, Letters, Int, COpaquePointer?) -> Int>>()
    private val putBytes =
        way("sqlite3_bind_blob")
            .reinterpret<CFunction<(COpaquePointer?, Int, COpaquePointer?, Int, COpaquePointer?) -> Int>>()
    private val putWhole = way("sqlite3_bind_int64").reinterpret<CFunction<(COpaquePointer?, Int, Long) -> Int>>()
    private val putPart = way("sqlite3_bind_double").reinterpret<CFunction<(COpaquePointer?, Int, Double) -> Int>>()
    private val putNothing = way("sqlite3_bind_null").reinterpret<CFunction<(COpaquePointer?, Int) -> Int>>()
    private val columns = way("sqlite3_column_count").reinterpret<CFunction<(COpaquePointer?) -> Int>>()
    private val called = way("sqlite3_column_name").reinterpret<CFunction<(COpaquePointer?, Int) -> Letters>>()
    private val kinds = way("sqlite3_column_type").reinterpret<CFunction<(COpaquePointer?, Int) -> Int>>()
    private val whole = way("sqlite3_column_int64").reinterpret<CFunction<(COpaquePointer?, Int) -> Long>>()
    private val part = way("sqlite3_column_double").reinterpret<CFunction<(COpaquePointer?, Int) -> Double>>()
    private val bytes = way("sqlite3_column_blob").reinterpret<CFunction<(COpaquePointer?, Int) -> COpaquePointer?>>()
    private val long = way("sqlite3_column_bytes").reinterpret<CFunction<(COpaquePointer?, Int) -> Int>>()

    fun open(path: Letters, into: CPointer<COpaquePointerVar>, how: Int): Int = opens(path, into, how, null)

    fun close(db: COpaquePointer?): Int = closes(db)

    fun wrong(db: COpaquePointer?): Letters = wrong.invoke(db)

    fun ready(db: COpaquePointer?, words: Letters, into: CPointer<COpaquePointerVar>): Int =
        readies(db, words, -1, into, null)

    fun step(asked: COpaquePointer?): Int = steps(asked)

    fun end(asked: COpaquePointer?): Int = ends(asked)

    fun lastRow(db: COpaquePointer?): Long = lastRow.invoke(db)

    fun changed(db: COpaquePointer?): Int = changed.invoke(db)

    fun put(asked: COpaquePointer?, at: Int, text: Letters, count: Int): Int = putText(asked, at, text, count, COPY)

    fun putBytes(asked: COpaquePointer?, at: Int, from: COpaquePointer?, count: Int): Int =
        putBytes.invoke(asked, at, from, count, COPY)

    fun put(asked: COpaquePointer?, at: Int, number: Long): Int = putWhole(asked, at, number)

    fun put(asked: COpaquePointer?, at: Int, number: Double): Int = putPart(asked, at, number)

    fun putNothing(asked: COpaquePointer?, at: Int): Int = putNothing.invoke(asked, at)

    fun columns(asked: COpaquePointer?): Int = columns.invoke(asked)

    fun called(asked: COpaquePointer?, column: Int): Letters = called.invoke(asked, column)

    fun kind(asked: COpaquePointer?, column: Int): Int = kinds(asked, column)

    fun whole(asked: COpaquePointer?, column: Int): Long = whole.invoke(asked, column)

    fun part(asked: COpaquePointer?, column: Int): Double = part.invoke(asked, column)

    fun bytes(asked: COpaquePointer?, column: Int): COpaquePointer? = bytes.invoke(asked, column)

    fun long(asked: COpaquePointer?, column: Int): Int = long.invoke(asked, column)
}
