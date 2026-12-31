// v2026.12.31
package kue.parts

import kue.base.Permissions
import kue.base.Phone
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusDenied
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType

/** The camera looking through a page of the app's own. */
fun eye() {
    Permissions.ways["android.permission.CAMERA"] =
        Permissions.Way(
            { AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) == AVAuthorizationStatusAuthorized },
            { AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) == AVAuthorizationStatusDenied },
        ) { done ->
            AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { yes -> Phone.onMain { done(yes) } }
        }
}
