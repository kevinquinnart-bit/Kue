// v2026.12.25
package kue.base

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.io.Reader
import java.io.StringReader
import java.io.Writer
import java.nio.charset.Charset

/** Kotlin's own short ways with files and streams, which it has only on Android. */
val File.extension: String
    get() = name.substringAfterLast('.', "")

val File.nameWithoutExtension: String
    get() = name.substringBeforeLast(".")

val File.invariantSeparatorsPath: String
    get() = path

fun File.inputStream(): FileInputStream = FileInputStream(this)

fun File.outputStream(): FileOutputStream = FileOutputStream(this)

fun File.reader(charset: Charset = Charsets.UTF_8): InputStreamReader = InputStreamReader(inputStream(), charset)

fun File.writer(charset: Charset = Charsets.UTF_8): OutputStreamWriter = OutputStreamWriter(outputStream(), charset)

fun File.bufferedReader(charset: Charset = Charsets.UTF_8): BufferedReader = BufferedReader(reader(charset))

fun File.bufferedWriter(charset: Charset = Charsets.UTF_8): BufferedWriter = BufferedWriter(writer(charset))

fun File.printWriter(charset: Charset = Charsets.UTF_8): PrintWriter = PrintWriter(bufferedWriter(charset))

fun File.readBytes(): ByteArray = inputStream().use { it.readNBytes(length().toInt()) }

fun File.writeBytes(bytes: ByteArray) = outputStream().use { it.write(bytes) }

fun File.appendBytes(bytes: ByteArray) = FileOutputStream(this, true).use { it.write(bytes) }

fun File.readText(charset: Charset = Charsets.UTF_8): String = housed(charset.decode(readBytes()))

fun File.writeText(text: String, charset: Charset = Charsets.UTF_8) = writeBytes(charset.encode(text))

fun File.appendText(text: String, charset: Charset = Charsets.UTF_8) = appendBytes(charset.encode(text))

fun File.readLines(charset: Charset = Charsets.UTF_8): List<String> {
    val all = readText(charset)
    if (all.isEmpty()) return emptyList()
    val lines = all.lines()
    return if (lines.last().isEmpty()) lines.dropLast(1) else lines
}

inline fun <T> File.useLines(charset: Charset = Charsets.UTF_8, block: (Sequence<String>) -> T): T =
    bufferedReader(charset).use { block(it.lineSequence()) }

fun File.forEachLine(charset: Charset = Charsets.UTF_8, action: (String) -> Unit) =
    useLines(charset) { l ->
        l.forEach(action)
    }

fun File.resolve(child: String): File = if (child.startsWith("/")) File(child) else File(this, child)

fun File.startsWith(other: File): Boolean = path == other.path || path.startsWith(other.path + "/")

fun File.relativeTo(base: File): File = File(path.removePrefix(base.path).trimStart('/'))

fun File.toRelativeString(base: File): String = path.removePrefix(base.path).trimStart('/')

fun File.copyTo(target: File, overwrite: Boolean = false, bufferSize: Int = 64 * 1024): File {
    if (!exists()) throw FileNotFoundException("$path: The source file doesn't exist.")
    if (target.exists() && !overwrite) throw IOException("$target: The destination file already exists.")
    target.parentFile?.mkdirs()
    inputStream().use { i -> target.outputStream().use { i.copyTo(it, bufferSize) } }
    return target
}

fun File.copyRecursively(target: File, overwrite: Boolean = false): Boolean {
    if (isDirectory) {
        target.mkdirs()
        return listFiles().orEmpty().all { it.copyRecursively(File(target, it.name), overwrite) }
    }
    copyTo(target, overwrite)
    return true
}

fun File.deleteRecursively(): Boolean {
    var all = true
    if (isDirectory) for (f in listFiles().orEmpty()) all = f.deleteRecursively() && all
    return (delete() || !exists()) && all
}

fun File.walkTopDown(): Sequence<File> = sequence {
    yield(this@walkTopDown)
    if (isDirectory) for (f in listFiles().orEmpty()) yieldAll(f.walkTopDown())
}

fun File.walkBottomUp(): Sequence<File> = sequence {
    if (isDirectory) for (f in listFiles().orEmpty()) yieldAll(f.walkBottomUp())
    yield(this@walkBottomUp)
}

fun File.walk(): Sequence<File> = walkTopDown()

fun InputStream.readBytes(): ByteArray = readAllBytes()

fun InputStream.copyTo(out: OutputStream, bufferSize: Int = 64 * 1024): Long {
    val room = ByteArray(bufferSize)
    var all = 0L
    while (true) {
        val n = read(room, 0, room.size)
        if (n < 0) return all
        out.write(room, 0, n)
        all += n
    }
}

fun InputStream.buffered(size: Int = 64 * 1024): BufferedInputStream =
    this as? BufferedInputStream ?: BufferedInputStream(this, size)

fun OutputStream.buffered(size: Int = 64 * 1024): BufferedOutputStream =
    this as? BufferedOutputStream ?: BufferedOutputStream(this, size)

fun InputStream.reader(charset: Charset = Charsets.UTF_8): InputStreamReader = InputStreamReader(this, charset)

fun InputStream.bufferedReader(charset: Charset = Charsets.UTF_8): BufferedReader = BufferedReader(reader(charset))

fun OutputStream.writer(charset: Charset = Charsets.UTF_8): OutputStreamWriter = OutputStreamWriter(this, charset)

fun OutputStream.bufferedWriter(charset: Charset = Charsets.UTF_8): BufferedWriter = BufferedWriter(writer(charset))

fun ByteArray.inputStream(): ByteArrayInputStream = ByteArrayInputStream(this)

fun String.byteInputStream(charset: Charset = Charsets.UTF_8): ByteArrayInputStream =
    ByteArrayInputStream(charset.encode(this))

fun String.reader(): StringReader = StringReader(this)

fun Reader.buffered(size: Int = 0): BufferedReader = this as? BufferedReader ?: BufferedReader(this)

fun Writer.buffered(size: Int = 0): BufferedWriter = this as? BufferedWriter ?: BufferedWriter(this)

fun Reader.readText(): String {
    val out = StringBuilder()
    val room = CharArray(8192)
    while (true) {
        val n = read(room, 0, room.size)
        if (n < 0) return out.toString()
        out.appendRange(room, 0, n)
    }
}

fun Reader.readLines(): List<String> = buffered().lineSequence().toList()

fun BufferedReader.lineSequence(): Sequence<String> = generateSequence { readLine() }

inline fun <T> Reader.useLines(block: (Sequence<String>) -> T): T = buffered().use { block(it.lineSequence()) }

fun Reader.forEachLine(action: (String) -> Unit) = useLines { it.forEach(action) }
