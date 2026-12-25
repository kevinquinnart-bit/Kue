// v2026.12.25
package javax.crypto.spec

import java.security.spec.AlgorithmParameterSpec
import java.security.spec.KeySpec
import javax.crypto.SecretKey

class SecretKeySpec(private val key: ByteArray, override val algorithm: String) : SecretKey, KeySpec {
    override val encoded: ByteArray
        get() = key.copyOf()

    override val format: String
        get() = "RAW"

    override fun equals(other: Any?): Boolean = other is SecretKeySpec && other.key.contentEquals(key)

    override fun hashCode(): Int = key.contentHashCode()
}

class GCMParameterSpec(val tLen: Int, val iV: ByteArray) : AlgorithmParameterSpec {
    constructor(tLen: Int, src: ByteArray, from: Int, len: Int) : this(tLen, src.copyOfRange(from, from + len))
}

class IvParameterSpec(val iV: ByteArray) : AlgorithmParameterSpec

class PBEKeySpec(val password: CharArray, val salt: ByteArray, val iterationCount: Int, val keyLength: Int) : KeySpec {
    fun clearPassword() = password.fill(' ')
}
