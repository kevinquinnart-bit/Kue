// v2026.12.25
package com.google.mlkit.vision.barcode

import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.io.Closeable
import platform.Vision.VNBarcodeObservation
import platform.Vision.VNBarcodeSymbologyEAN13
import platform.Vision.VNBarcodeSymbologyEAN8
import platform.Vision.VNBarcodeSymbologyQR
import platform.Vision.VNBarcodeSymbologyUPCE
import platform.Vision.VNDetectBarcodesRequest

class BarcodeScannerOptions private constructor(internal val kinds: List<Int>) {
    class Builder {
        private var kinds: List<Int> = emptyList()

        fun setBarcodeFormats(first: Int, vararg more: Int): Builder = apply { kinds = listOf(first) + more.toList() }

        fun build(): BarcodeScannerOptions = BarcodeScannerOptions(kinds)
    }
}

/** The barcodes in a picture. */
class BarcodeScanner internal constructor(private val how: BarcodeScannerOptions) : Closeable {
    fun process(image: InputImage): Task<List<Barcode>> = Task {
        val ask = VNDetectBarcodesRequest()
        val names =
            how.kinds
                .mapNotNull {
                    when (it) {
                        // An American twelve-figure code is read as the thirteen-figure kind with a nought in front.
                        Barcode.FORMAT_EAN_13,
                        Barcode.FORMAT_UPC_A -> VNBarcodeSymbologyEAN13
                        Barcode.FORMAT_EAN_8 -> VNBarcodeSymbologyEAN8
                        Barcode.FORMAT_UPC_E -> VNBarcodeSymbologyUPCE
                        Barcode.FORMAT_QR_CODE -> VNBarcodeSymbologyQR
                        else -> null
                    }
                }
                .distinct()
        if (names.isNotEmpty()) ask.symbologies = names
        image.look(ask)
        ask.results.orEmpty().mapNotNull { (it as? VNBarcodeObservation)?.payloadStringValue }.map { Barcode(it) }
    }

    override fun close() {}
}

object BarcodeScanning {
    fun getClient(how: BarcodeScannerOptions): BarcodeScanner = BarcodeScanner(how)
}
