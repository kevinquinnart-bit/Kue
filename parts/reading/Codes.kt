// v2026.12.31
package com.google.mlkit.vision.codescanner

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.common.Barcode
import kotlinx.coroutines.CancellationException
import kue.base.Phone
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureMetadataOutput
import platform.AVFoundation.AVCaptureMetadataOutputObjectsDelegateProtocol
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMetadataMachineReadableCodeObject
import platform.AVFoundation.AVMetadataObjectTypeAztecCode
import platform.AVFoundation.AVMetadataObjectTypeCode128Code
import platform.AVFoundation.AVMetadataObjectTypeCode39Code
import platform.AVFoundation.AVMetadataObjectTypeCode93Code
import platform.AVFoundation.AVMetadataObjectTypeDataMatrixCode
import platform.AVFoundation.AVMetadataObjectTypeEAN13Code
import platform.AVFoundation.AVMetadataObjectTypeEAN8Code
import platform.AVFoundation.AVMetadataObjectTypeITF14Code
import platform.AVFoundation.AVMetadataObjectTypePDF417Code
import platform.AVFoundation.AVMetadataObjectTypeQRCode
import platform.AVFoundation.AVMetadataObjectTypeUPCECode
import platform.AVFoundation.requestAccessForMediaType
import platform.UIKit.NSLayoutConstraint
import platform.UIKit.NSTextAlignmentCenter
import platform.UIKit.UIButton
import platform.UIKit.UIButtonTypeSystem
import platform.UIKit.UIColor
import platform.UIKit.UIControlEventTouchUpInside
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UIAction
import platform.UIKit.UIFont
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UIInterfaceOrientationUnknown
import platform.UIKit.UILabel
import platform.UIKit.UIModalPresentationFullScreen
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_queue_create

/** The page that reads one code, a square one or a barcode, held up to the camera. */
interface GmsBarcodeScanner {
    fun startScan(): Task<Barcode>
}

object GmsBarcodeScanning {
    fun getClient(context: Context): GmsBarcodeScanner =
        object : GmsBarcodeScanner {
            override fun startScan(): Task<Barcode> = Task.later { done ->
                AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { yes ->
                    Phone.onMain {
                        val camera = if (yes) AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo) else null
                        val from = camera?.let { AVCaptureDeviceInput.deviceInputWithDevice(it, null) }
                        if (from == null) done(Result.failure(IllegalStateException("no camera")))
                        else
                            Phone.present(
                                CodePage(from) { said ->
                                    done(
                                        if (said == null) Result.failure(CancellationException("closed"))
                                        else Result.success(Barcode(said))
                                    )
                                }
                            )
                    }
                }
            }
        }
}

private val KINDS =
    listOf(
        AVMetadataObjectTypeQRCode,
        AVMetadataObjectTypeEAN13Code,
        AVMetadataObjectTypeEAN8Code,
        AVMetadataObjectTypeUPCECode,
        AVMetadataObjectTypeCode128Code,
        AVMetadataObjectTypeCode39Code,
        AVMetadataObjectTypeCode93Code,
        AVMetadataObjectTypeITF14Code,
        AVMetadataObjectTypeAztecCode,
        AVMetadataObjectTypeDataMatrixCode,
        AVMetadataObjectTypePDF417Code,
    )

private class CodePage(from: AVCaptureDeviceInput, private val done: (String?) -> Unit) : UIViewController(null, null) {
    private val session = AVCaptureSession()
    private val line = dispatch_queue_create("kue.codes", null)
    private val seen = AVCaptureVideoPreviewLayer(session = session)
    private val ear = Ear { found(it) }
    private var over = false

    init {
        modalPresentationStyle = UIModalPresentationFullScreen
        if (session.canAddInput(from)) session.addInput(from)
        val codes = AVCaptureMetadataOutput()
        if (session.canAddOutput(codes)) {
            session.addOutput(codes)
            codes.setMetadataObjectsDelegate(ear, dispatch_get_main_queue())
            codes.metadataObjectTypes = KINDS.filter { it in codes.availableMetadataObjectTypes }
        }
    }

    override fun viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = UIColor.blackColor
        seen.videoGravity = AVLayerVideoGravityResizeAspectFill
        view.layer.addSublayer(seen)
        val words = UILabel()
        words.text = "Hold the code in view"
        words.textColor = UIColor.whiteColor
        words.font = UIFont.boldSystemFontOfSize(20.0)
        words.textAlignment = NSTextAlignmentCenter
        words.numberOfLines = 0
        val close = UIButton.buttonWithType(UIButtonTypeSystem)
        close.setTitle("Close", UIControlStateNormal)
        close.setTitleColor(UIColor.whiteColor, UIControlStateNormal)
        close.titleLabel?.font = UIFont.boldSystemFontOfSize(18.0)
        close.backgroundColor = UIColor.blackColor.colorWithAlphaComponent(0.6)
        close.layer.cornerRadius = 24.0
        close.addAction(UIAction.actionWithHandler { found(null) }, UIControlEventTouchUpInside)
        for (v in listOf(words, close)) {
            v.translatesAutoresizingMaskIntoConstraints = false
            view.addSubview(v)
        }
        val safe = view.safeAreaLayoutGuide
        NSLayoutConstraint.activateConstraints(
            listOf(
                words.topAnchor.constraintEqualToAnchor(safe.topAnchor, 24.0),
                words.leadingAnchor.constraintEqualToAnchor(safe.leadingAnchor, 24.0),
                words.trailingAnchor.constraintEqualToAnchor(safe.trailingAnchor, -24.0),
                close.bottomAnchor.constraintEqualToAnchor(safe.bottomAnchor, -24.0),
                close.centerXAnchor.constraintEqualToAnchor(safe.centerXAnchor),
                close.widthAnchor.constraintEqualToConstant(140.0),
                close.heightAnchor.constraintEqualToConstant(48.0),
            )
        )
        dispatch_async(line) { session.startRunning() }
    }

    override fun viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        seen.setFrame(view.bounds)
        val way = view.window?.windowScene?.interfaceOrientation ?: return
        if (way == UIInterfaceOrientationUnknown) return
        seen.connection?.let { if (it.supportsVideoOrientation) it.videoOrientation = way }
    }

    private fun found(said: String?) {
        if (over) return
        over = true
        if (said != null) UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium).impactOccurred()
        dispatch_async(line) { session.stopRunning() }
        dismissViewControllerAnimated(true) { done(said) }
    }

    private class Ear(private val told: (String) -> Unit) : NSObject(), AVCaptureMetadataOutputObjectsDelegateProtocol {
        override fun captureOutput(
            output: AVCaptureOutput,
            didOutputMetadataObjects: List<*>,
            fromConnection: AVCaptureConnection,
        ) {
            didOutputMetadataObjects.firstNotNullOfOrNull { (it as? AVMetadataMachineReadableCodeObject)?.stringValue }?.let(told)
        }
    }
}
