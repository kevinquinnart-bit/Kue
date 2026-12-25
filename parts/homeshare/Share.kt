// v2026.12.25
package com.hierynomus.smbj.share

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msdtyp.FileTime
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.msfscc.fileinformation.FileAllInformation
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation
import com.hierynomus.msfscc.fileinformation.FileStandardInformation
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2CreateOptions
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.leave
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import kue.parts.smb.Put
import kue.parts.smb.SmbNo
import kue.parts.smb.Talk
import kue.parts.smb.i32
import kue.parts.smb.i64
import kue.parts.smb.narrow
import kue.parts.smb.u16
import kue.parts.smb.u8
import kue.parts.smb.wide

open class Share internal constructor(internal val talk: Talk, internal val tree: Int) : Closeable {
    override fun close() {
        runCatching { leave(talk, tree) }
    }
}

class ShareInfo internal constructor(val totalSpace: Long, val freeSpace: Long) {
    val callerFreeSpace: Long
        get() = freeSpace
}

/** One of a computer's shared folders, and what is in it. Folders in a path are parted by "\". */
class DiskShare internal constructor(talk: Talk, tree: Int) : Share(talk, tree) {
    internal class Open(val id: ByteArray, val size: Long, val folder: Boolean)

    internal fun open(path: String, access: Int, share: Int, how: Int, options: Int, attributes: Int = 0): Open {
        val name = path.trim('\\').wide()
        val body =
            Put(64 + name.size)
                .s(57)
                .b(0)
                .b(0)
                .i(2)
                .l(0)
                .l(0)
                .i(access)
                .i(attributes)
                .i(share)
                .i(how)
                .i(options)
                .s(120)
                .s(name.size)
                .i(0)
                .i(0)
                .put(name.ifEmpty0())
                .bytes()
        val a = talk.ask(Talk.CREATE, body, tree).all
        return Open(a.copyOfRange(128, 144), a.i64(112), a.i32(120) and 16 != 0)
    }

    private fun ByteArray.ifEmpty0() = if (isEmpty()) ByteArray(1) else this

    internal fun shut(id: ByteArray) {
        talk.ask(Talk.CLOSE, Put().s(24).s(0).i(0).put(id).bytes(), tree)
    }

    private inline fun <T> with(path: String, access: Int, options: Int = 0, work: (Open) -> T): T {
        val o = open(path, access, 7, 1, options)
        try {
            return work(o)
        } finally {
            runCatching { shut(o.id) }
        }
    }

    private fun look(path: String): Open? =
        try {
            with(path, READ_ABOUT) { it }
        } catch (e: SmbNo) {
            if (e.code !in MISSING) throw e
            null
        }

    fun folderExists(path: String): Boolean = look(path)?.folder == true

    fun fileExists(path: String): Boolean = look(path)?.folder == false

    fun mkdir(path: String) {
        shut(open(path, READ_ABOUT, 7, 2, 1).id)
    }

    fun rm(path: String) = remove(path, 0x40)

    fun rmdir(path: String, everything: Boolean) {
        if (everything)
            for (f in list(path)) {
                if (f.fileName == "." || f.fileName == "..") continue
                val inside = path + "\\" + f.fileName
                if (f.fileAttributes and 16L != 0L) rmdir(inside, true) else rm(inside)
            }
        remove(path, 1)
    }

    private fun remove(path: String, options: Int) = with(path, AccessMask.DELETE.bits, options) { o -> away(o.id) }

    internal fun away(id: ByteArray) {
        talk.ask(Talk.SET, Put().s(33).b(1).b(13).i(1).s(96).s(0).i(0).put(id).b(1).bytes(), tree)
    }

    internal fun name(id: ByteArray, to: String, over: Boolean) {
        val name = to.trim('\\').wide()
        val inside = Put().b(if (over) 1 else 0).zero(7).l(0).i(name.size).put(name).bytes()
        talk.ask(Talk.SET, Put().s(33).b(1).b(10).i(inside.size).s(96).s(0).i(0).put(id).put(inside).bytes(), tree)
    }

    fun getFileInformation(path: String): FileAllInformation =
        with(path, READ_ABOUT) { FileAllInformation(FileStandardInformation(it.size, it.folder)) }

    val shareInformation: ShareInfo
        get() =
            with("", READ_ABOUT) { o ->
                val body = Put().s(41).b(2).b(7).i(64).s(0).s(0).i(0).i(0).i(0).put(o.id).b(0).bytes()
                val a = talk.ask(Talk.ASK, body, tree).all
                val at = a.u16(66)
                val one = a.i32(at + 24).toLong() * a.i32(at + 28)
                ShareInfo(a.i64(at) * one, a.i64(at + 8) * one)
            }

    /** Everything in a folder. */
    fun list(path: String, which: String = "*"): List<FileIdBothDirectoryInformation> =
        with(path, 0x81 or 0x100000, 1) { o ->
            val out = ArrayList<FileIdBothDirectoryInformation>()
            val name = which.wide()
            while (true) {
                val body = Put().s(33).b(1).b(0).i(0).put(o.id).s(96).s(name.size).i(65536).put(name).bytes()
                val said = talk.ask(Talk.LIST, body, tree, setOf(Talk.NO_MORE_FILES, Talk.NO_SUCH_FILE))
                if (said.code != 0) break
                val a = said.all
                var at = a.u16(66)
                while (true) {
                    out +=
                        FileIdBothDirectoryInformation(
                            a.narrow(at + 64, a.i32(at + 60)),
                            a.i64(at + 40),
                            a.i32(at + 56).toLong(),
                            FileTime(a.i64(at + 24)),
                            FileTime(a.i64(at + 32)),
                            FileTime(a.i64(at + 8)),
                        )
                    val next = a.i32(at)
                    if (next == 0) break
                    at += next
                }
            }
            out
        }

    fun openFile(
        path: String,
        access: Set<AccessMask>,
        attributes: Set<FileAttributes>?,
        share: Set<SMB2ShareAccess>,
        how: SMB2CreateDisposition,
        options: Set<SMB2CreateOptions>?,
    ): File =
        File(
            this,
            open(
                path,
                access.fold(0x80) { n, a -> n or a.bits },
                share.fold(0) { n, a -> n or a.value },
                how.value,
                options.orEmpty().fold(0) { n, a -> n or a.value },
                attributes.orEmpty().fold(0) { n, a -> n or a.value.toInt() },
            ),
        )

    companion object {
        private const val READ_ABOUT = 0x80
        private val MISSING = setOf(Talk.NAME_NOT_FOUND, Talk.PATH_NOT_FOUND, Talk.NO_SUCH_FILE, Talk.NOT_A_FOLDER)
    }
}

/** An open file on the computer. */
class File internal constructor(private val on: DiskShare, private val open: DiskShare.Open) : Closeable {
    private var shut = false

    fun read(into: ByteArray, at: Long, from: Int = 0, count: Int = into.size): Int {
        val want = minOf(count, on.talk.most)
        val body = Put().s(49).b(0x50).b(0).i(want).l(at).put(open.id).i(0).i(0).i(0).s(0).s(0).b(0).bytes()
        val said = on.talk.ask(Talk.READ, body, on.tree, setOf(Talk.END_OF_FILE))
        if (said.code != 0) return -1
        val n = said.all.i32(68)
        said.all.copyInto(into, from, said.all.u8(66), said.all.u8(66) + n)
        return n
    }

    fun write(from: ByteArray, at: Long, first: Int = 0, count: Int = from.size): Int {
        var done = 0
        while (done < count) {
            val n = minOf(count - done, on.talk.most)
            val body =
                Put(48 + n)
                    .s(49)
                    .s(112)
                    .i(n)
                    .l(at + done)
                    .put(open.id)
                    .i(0)
                    .i(0)
                    .s(0)
                    .s(0)
                    .i(0)
                    .put(from.copyOfRange(first + done, first + done + n))
                    .bytes()
            done += on.talk.ask(Talk.WRITE, body, on.tree).all.i32(68)
        }
        return done
    }

    val inputStream: InputStream
        get() =
            object : InputStream() {
                private var at = 0L

                override fun read(): Int {
                    val one = ByteArray(1)
                    return if (read(one, 0, 1) < 1) -1 else one[0].toInt() and 0xFF
                }

                override fun read(into: ByteArray, from: Int, count: Int): Int {
                    if (count == 0) return 0
                    return this@File.read(into, at, from, count).also { if (it > 0) at += it }
                }
            }

    val outputStream: OutputStream
        get() =
            object : OutputStream() {
                private var at = 0L

                override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

                override fun write(from: ByteArray, first: Int, count: Int) {
                    at += this@File.write(from, at, first, count)
                }
            }

    fun rename(to: String, over: Boolean = false) = on.name(open.id, to, over)

    fun deleteOnClose() = on.away(open.id)

    fun flush() {}

    override fun close() {
        if (shut) return
        shut = true
        on.shut(open.id)
    }
}
