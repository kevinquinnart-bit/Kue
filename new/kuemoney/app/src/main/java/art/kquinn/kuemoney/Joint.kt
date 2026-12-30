// v2026.12.30
package art.kquinn.kuemoney

import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** One shared budget line as both phones keep it. [changed]: when it was last changed (ms); [gone]: removed. */
data class SharedLine(
    val id: String = "",
    val section: String = "",
    val name: String = "",
    val pence: Long = 0,
    val every: String = "month",
    val who: String = "",
    val changed: Long = 0,
    val gone: Boolean = false,
    /** "phone" or "web": where it was last changed. */
    val by: String = "phone",
)

/** A payment the partner sees but can't change. */
data class FixedRow(val section: String = "", val name: String = "", val monthly: Long = 0, val who: String = "")

/** What the store holds once unlocked. [partner]: the partner's name as used in "Belongs to". */
data class JointDoc(
    val v: Int = 1,
    val lines: List<SharedLine> = emptyList(),
    val fixed: List<FixedRow> = emptyList(),
    val partner: String = "",
    val updated: Long = 0,
    /** How money is written, so that the partner's page writes it the same. */
    val sign: String = "£",
)

object Joint {
    /** Where the partner's page is. Its address carries the household after #, which never leaves the phone. */
    const val PAGE = "https://kevinquinnart-bit.github.io/Kue/money/"

    /** Removed lines are remembered this long, so both phones hear of it. */
    const val KEEP_GONE_MS = 120L * 24 * 3600 * 1000

    /** A new household: 32 random bytes as 64 letters and numbers. */
    fun newHousehold(): String {
        val b = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return b.joinToString("") { "%02x".format(it) }
    }

    /** The lock's key, made from the password with the household as salt; the web page makes the same one. */
    fun key(password: String, household: String): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), household.toByteArray(Charsets.UTF_8), 210_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded.also {
            spec.clearPassword()
        }
    }

    /** [text] locked: base64 of 12 bytes of nonce then AES-256-GCM. */
    fun seal(
        text: String,
        key: ByteArray,
        iv: ByteArray = ByteArray(12).also { SecureRandom().nextBytes(it) },
    ): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return Base64.getEncoder().encodeToString(iv + c.doFinal(text.toByteArray(Charsets.UTF_8)))
    }

    /** The text in [locked]; null when the key is wrong. */
    fun open(locked: String, key: ByteArray): String? = runCatching {
        val all = Base64.getDecoder().decode(locked)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, all, 0, 12))
        String(c.doFinal(all, 12, all.size - 12), Charsets.UTF_8)
    }
        .getOrNull()

    /** Whether a budget line is part of the joint budget: shared, or the partner's. */
    fun isJoint(who: String, partner: String): Boolean =
        who.isBlank() || (partner.isNotBlank() && who.trim().equals(partner.trim(), ignoreCase = true))

    /** The payments that are part of the joint budget. Cards and loans never are: they stay on this phone. */
    fun fixed(payments: List<Payment>, partner: String): List<FixedRow> =
        Budget.rows(emptyList(), payments, emptyList())
            .filter { isJoint(it.who, partner) }
            .map { FixedRow(it.section, it.name, it.monthly, it.who) }

    /**
     * Lines the store still has from when they were shared, and that belong to someone else now. Each is marked
     * removed, later than anything done to it there, so it goes from the partner's page.
     */
    fun takenBack(lines: List<Line>, remote: List<SharedLine>, partner: String): List<SharedLine> {
        val own = lines.filter { !isJoint(it.who, partner) }.associateBy { it.id }
        return remote
            .filter { !it.gone }
            .mapNotNull { r ->
                own[r.id]?.let { SharedLine(id = r.id, changed = maxOf(it.changed, r.changed + 1), gone = true) }
            }
    }

    /**
     * Both sides put together: for each line the latest change wins; on a tie, a removal wins. Old removals are
     * dropped.
     */
    fun merge(a: List<SharedLine>, b: List<SharedLine>, now: Long): List<SharedLine> =
        (a + b)
            .groupBy { it.id }
            .values
            .map { same -> same.maxWith(compareBy<SharedLine>({ it.changed }, { it.gone })) }
            .filter { !it.gone || now - it.changed < KEEP_GONE_MS }
            .sortedBy { it.name.lowercase(Locale.UK) }

    /** A line as read from the store: anything missing (an older page) put back to its plain value. */
    fun clean(s: SharedLine): SharedLine {
        val id: String? = s.id
        val sec: String? = s.section
        val n: String? = s.name
        val e: String? = s.every
        val w: String? = s.who
        val b: String? = s.by
        return s.copy(
            id = id ?: "",
            section = sec ?: Budget.OTHER,
            name = n ?: "",
            every = e ?: "month",
            who = w ?: "",
            by = b ?: "web",
        )
    }

    fun shared(l: Line, now: Long): SharedLine =
        SharedLine(l.id, l.section, l.name, l.pence, l.every, l.who, if (l.changed > 0) l.changed else now)

    /** A shared line back into a budget line, keeping this phone's own extras (spending category, bank match). */
    fun toLine(s: SharedLine, old: Line?): Line =
        (old ?: Line(id = s.id)).copy(
            section = s.section,
            name = s.name,
            pence = s.pence,
            every = s.every,
            who = s.who,
            changed = s.changed,
        )
}
