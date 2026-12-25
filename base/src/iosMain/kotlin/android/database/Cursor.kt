// v2026.12.25
package android.database

import android.os.Bundle
import java.io.Closeable

open class SQLException(message: String? = null) : RuntimeException(message)

/** Rows of an answer, one at a time. */
interface Cursor : Closeable {
    val count: Int
    var position: Int
    val columnNames: Array<String>

    val columnCount: Int
        get() = columnNames.size

    fun value(column: Int): Any?

    val extras: Bundle?
        get() = null

    fun moveToPosition(to: Int): Boolean {
        position = to.coerceIn(-1, count)
        return position in 0 until count
    }

    fun moveToFirst(): Boolean = moveToPosition(0)

    fun moveToNext(): Boolean = moveToPosition(position + 1)

    fun moveToPrevious(): Boolean = moveToPosition(position - 1)

    fun moveToLast(): Boolean = moveToPosition(count - 1)

    val isAfterLast: Boolean
        get() = position >= count

    fun getColumnIndex(name: String): Int = columnNames.indexOfFirst { it.equals(name, ignoreCase = true) }

    fun getColumnIndexOrThrow(name: String): Int =
        getColumnIndex(name).also { if (it < 0) throw IllegalArgumentException("column '$name' does not exist") }

    fun getColumnName(column: Int): String = columnNames[column]

    fun isNull(column: Int): Boolean = value(column) == null

    fun getString(column: Int): String? = value(column)?.toString()

    fun getLong(column: Int): Long =
        when (val v = value(column)) {
            is Number -> v.toLong()
            is Boolean -> if (v) 1 else 0
            else -> v?.toString()?.toDoubleOrNull()?.toLong() ?: 0
        }

    fun getInt(column: Int): Int = getLong(column).toInt()

    fun getDouble(column: Int): Double =
        (value(column) as? Number)?.toDouble() ?: value(column)?.toString()?.toDoubleOrNull() ?: 0.0

    fun getFloat(column: Int): Float = getDouble(column).toFloat()

    fun getBlob(column: Int): ByteArray? = value(column) as? ByteArray

    val isClosed: Boolean
        get() = false

    override fun close() {}
}

/** Rows made by hand. */
open class MatrixCursor(override val columnNames: Array<String>, size: Int = 16) : Cursor {
    private val rows = ArrayList<Array<out Any?>>()
    override var position: Int = -1

    override val count: Int
        get() = rows.size

    override fun value(column: Int): Any? = rows[position][column]

    fun addRow(row: Array<out Any?>) {
        rows += row
    }

    fun newRow(): RowBuilder = RowBuilder(arrayOfNulls<Any?>(columnNames.size).also { rows += it })

    inner class RowBuilder internal constructor(private val row: Array<Any?>) {
        private var at = 0

        fun add(value: Any?): RowBuilder = apply { row[at++] = value }

        fun add(name: String, value: Any?): RowBuilder = apply { row[getColumnIndex(name)] = value }
    }

    override var extras: Bundle? = null
}

object DatabaseUtils {
    fun sqlEscapeString(text: String): String = "'" + text.replace("'", "''") + "'"
}
