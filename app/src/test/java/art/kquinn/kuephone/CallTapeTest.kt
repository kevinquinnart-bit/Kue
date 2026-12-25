// v2026.12.25
package art.kquinn.kuephone

import android.telecom.Call
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which call is recorded, what a recording is called, and who the listener answers. */
class CallTapeTest {
    private fun pick(cur: String?, vararg calls: Pair<String, Int>): String? =
        CallTape.pick(calls.map { it.first }, cur) { c -> calls.first { it.first == c }.second }

    @Test
    fun theCallBeingTalkedOn() {
        assertNull(pick(null, "a" to Call.STATE_RINGING))
        assertNull(pick(null, "a" to Call.STATE_DIALING))
        assertEquals("a", pick(null, "a" to Call.STATE_ACTIVE))
        // On hold, it goes on; with the other one answered, on to that.
        assertEquals("a", pick("a", "a" to Call.STATE_HOLDING))
        assertEquals("a", pick("a", "a" to Call.STATE_ACTIVE, "b" to Call.STATE_RINGING))
        assertEquals("b", pick("a", "a" to Call.STATE_HOLDING, "b" to Call.STATE_ACTIVE))
        assertEquals("a", pick("b", "a" to Call.STATE_ACTIVE, "b" to Call.STATE_DISCONNECTED))
        assertNull(pick("a", "a" to Call.STATE_DISCONNECTED))
        assertNull(pick("a"))
    }

    private fun tape(created: Long, number: String, at: Long = created + 9_000) =
        Tape(File(""), created, at, true, 61, number)

    @Test
    fun itsNameSaysIt() {
        val t = tape(1_766_694_000_000, "+44 7342 328616")
        val f = File("/x/" + t.name("m4a"))
        assertEquals("1766694000000_1766694009000_out_61_+447342328616.m4a", f.name)
        assertEquals(t.copy(file = f, number = "+447342328616"), Tape.of(f))
        assertEquals("", Tape.of(File(tape(1, "").name("aac")))!!.number)
        assertNull(Tape.of(File("other.m4a")))
        assertNull(Tape.of(File("a_b_out_1_2.m4a")))
    }

    @Test
    fun foundByItsCall() {
        val a = tape(1_000_000, "+447342328616")
        val b = tape(1_000_000, "+447342328616", at = 1_200_000)
        val c = tape(9_000_000, "02071234567")
        // Two stretches of one call, in the order they were.
        assertEquals(listOf(a, b), Tapes.of(listOf(c, b, a), 1_000_400, "07342 328616"))
        assertTrue(Tapes.of(listOf(c, b, a), 1_000_400, "07342 328617").isEmpty())
        assertTrue(Tapes.of(listOf(c, b, a), 1_100_000, "07342 328616").isEmpty())
    }

    /** The head of each piece, read back as anything that plays it does. */
    @Test
    fun eachPieceSaysHowLongItIs() {
        for (n in listOf(1, 170, 171, 1500, 8000)) {
            val h = CallTape.head(n).map { it.toInt() and 0xff }
            assertEquals(0xfff, h[0] shl 4 or (h[1] shr 4))
            assertEquals("low complexity", 1, h[2] shr 6)
            assertEquals("48,000", 3, h[2] shr 2 and 15)
            assertEquals("one side", 1, (h[2] and 1 shl 2) or (h[3] shr 6))
            assertEquals(n + 7, (h[3] and 3 shl 11) or (h[4] shl 3) or (h[5] shr 5))
        }
    }

    private fun meets(theirs: String, mine: String): Pair<Boolean, Boolean> {
        val a = PipedInputStream(4096)
        val toA = PipedOutputStream(a)
        val b = PipedInputStream(4096)
        val toB = PipedOutputStream(b)
        var there = false
        val t = thread {
            there =
                toB.use { o ->
                    runCatching { Seal.answer(DataInputStream(a), DataOutputStream(o), Seal.bytes(theirs)) }
                        .getOrDefault(false)
                }
        }
        val here =
            runCatching { Seal.call(DataInputStream(b), DataOutputStream(toA), Seal.bytes(mine)) }.getOrDefault(false)
        t.join(5_000)
        return there to here
    }

    @Test
    fun onlyWhoHasTheSecretHears() {
        val word = Seal.made()
        assertEquals(64, word.length)
        assertEquals(word, Seal.text(Seal.bytes(word)))
        assertEquals(true to true, meets(word, word))
        assertEquals(false to false, meets(word, Seal.made()))
    }

    /** What the phone's shell is asked to run, by a shell here: it has what it needs, and is let go of. */
    @Test
    fun itIsStartedAsItShouldBe() {
        val c = Ear.command("/data/app/~~x==/base.apk", 23456, "ab12")
        val dir = File(System.getProperty("java.io.tmpdir"), "ear" + System.nanoTime()).apply { mkdirs() }
        val out = File(dir, "out")
        val runs = File(dir, "app_process")
        runs.writeText("#!/bin/sh\necho \"\$KUE_PORT \$KUE_WORD \$CLASSPATH \$*\" > $out.tmp; mv $out.tmp $out\n")
        runs.setExecutable(true)
        for (n in listOf("pkill")) File(dir, n).apply { writeText("#!/bin/sh\n") }.setExecutable(true)
        val p =
            ProcessBuilder("sh", "-c", c.replace("/data/local/tmp/kuephone_calls.log", "$dir/log"))
                .also { it.environment()["PATH"] = "$dir:" + System.getenv("PATH") }
                .start()
        p.waitFor()
        for (n in 1..50) if (!out.exists()) Thread.sleep(100)
        assertEquals(
            "23456 ab12 /data/app/~~x==/base.apk " +
                "/system/bin --nice-name=kuephone_calls art.kquinn.kuephone.CallEar",
            out.readText().trim(),
        )
        assertFalse(CallEar::class.java.getMethod("main", Array<String>::class.java).isVarArgs)
        dir.deleteRecursively()
    }
}
