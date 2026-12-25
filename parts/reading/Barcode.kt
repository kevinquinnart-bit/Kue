// v2026.12.25
package com.google.mlkit.vision.barcode.common

class Barcode internal constructor(val rawValue: String?) {
    companion object {
        const val FORMAT_EAN_13 = 32
        const val FORMAT_EAN_8 = 64
        const val FORMAT_QR_CODE = 256
        const val FORMAT_UPC_A = 512
        const val FORMAT_UPC_E = 1024
    }
}
