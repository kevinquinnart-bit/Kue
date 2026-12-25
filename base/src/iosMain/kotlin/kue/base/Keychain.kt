// v2026.12.25
package kue.base

import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/** Small secrets, kept by the iPhone itself and never in a backup of the app's files. */
object Keychain {
    private fun <T> asked(
        name: String,
        more: (CFMutableDictionaryRef?) -> Unit = {},
        use: (CFMutableDictionaryRef?) -> T,
    ): T {
        val q =
            CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        val service = CFBridgingRetain("kue")
        val account = CFBridgingRetain(name)
        CFDictionaryAddValue(q, kSecClass, kSecClassGenericPassword)
        CFDictionaryAddValue(q, kSecAttrService, service)
        CFDictionaryAddValue(q, kSecAttrAccount, account)
        more(q)
        try {
            return use(q)
        } finally {
            CFRelease(q)
            CFRelease(service)
            CFRelease(account)
        }
    }

    fun read(name: String): ByteArray? =
        asked(name, { CFDictionaryAddValue(it, kSecReturnData, kCFBooleanTrue) }) { q ->
            memScoped {
                val out = alloc<CFTypeRefVar>()
                if (SecItemCopyMatching(q, out.ptr) != 0) null else (CFBridgingRelease(out.value) as? NSData)?.toBytes()
            }
        }

    fun keep(name: String, value: ByteArray): Boolean {
        forget(name)
        val data = CFBridgingRetain(value.toNSData())
        return asked(
                name,
                {
                    CFDictionaryAddValue(it, kSecValueData, data)
                    CFDictionaryAddValue(it, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
                },
            ) { q ->
                SecItemAdd(q, null) == 0
            }
            .also { CFRelease(data) }
    }

    fun forget(name: String) {
        asked(name) { SecItemDelete(it) }
    }
}
