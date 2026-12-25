// v2026.12.25
package android.security.keystore

import java.security.GeneralSecurityException
import java.security.spec.AlgorithmParameterSpec

class KeyPermanentlyInvalidatedException : GeneralSecurityException("the key is no longer good")

class UserNotAuthenticatedException : GeneralSecurityException("not unlocked")

object KeyProperties {
    const val KEY_ALGORITHM_AES = "AES"
    const val PURPOSE_ENCRYPT = 1
    const val PURPOSE_DECRYPT = 2
    const val BLOCK_MODE_GCM = "GCM"
    const val BLOCK_MODE_CBC = "CBC"
    const val ENCRYPTION_PADDING_NONE = "NoPadding"
    const val ENCRYPTION_PADDING_PKCS7 = "PKCS7Padding"
    const val AUTH_BIOMETRIC_STRONG = 2
    const val AUTH_DEVICE_CREDENTIAL = 1
}

class KeyGenParameterSpec private constructor(val keystoreAlias: String) : AlgorithmParameterSpec {
    class Builder(private val name: String, purposes: Int) {
        fun setBlockModes(vararg modes: String): Builder = this

        fun setEncryptionPaddings(vararg ways: String): Builder = this

        fun setKeySize(bits: Int): Builder = this

        fun setRandomizedEncryptionRequired(on: Boolean): Builder = this

        fun setUserAuthenticationRequired(on: Boolean): Builder = this

        fun setUserAuthenticationParameters(seconds: Int, kinds: Int): Builder = this

        fun setInvalidatedByBiometricEnrollment(on: Boolean): Builder = this

        fun setUnlockedDeviceRequired(on: Boolean): Builder = this

        fun build(): KeyGenParameterSpec = KeyGenParameterSpec(name)
    }
}
