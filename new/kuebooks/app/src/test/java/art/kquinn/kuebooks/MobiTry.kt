package art.kquinn.kuebooks

import java.io.File
import org.junit.Test

class MobiTry {
    @Test
    fun all() {
        for (f in File("/home/claude/work/fmt/libmobi/tests/samples").listFiles()!!.sorted()) {
            val r = runCatching { Mobi(f.readBytes()).read() }
            val m = r.getOrNull()
            println(
                f.name +
                    " -> " +
                    if (m == null) r.exceptionOrNull().toString()
                    else
                        "'${m.title}' by '${m.author}' parts ${m.parts.size} letters ${m.parts.sumOf { BookText.lines(it).sumOf { l -> l.length } }} contents ${m.contents.size} ${m.contents.take(3)} files ${m.files.keys.take(4)} cover ${m.cover}"
            )
            if (m != null) {
                val d =
                    File("/tmp/mobi/" + f.nameWithoutExtension).apply {
                        deleteRecursively()
                        mkdirs()
                    }
                m.parts.forEachIndexed { i, p -> File(d, Made.nameOf(i)).writeText(p) }
                m.files.forEach { (n, b) -> File(d, n).writeBytes(b) }
            }
        }
    }
}
