// v2026.12.25
package kue.base

import android.os.Handler
import platform.Foundation.NSCalendar
import platform.Foundation.NSDate
import platform.Foundation.NSLocale
import platform.UIKit.NSLayoutConstraint
import platform.UIKit.NSTextAlignmentCenter
import platform.UIKit.UIAction
import platform.UIKit.UIBarButtonItem
import platform.UIKit.UIColor
import platform.UIKit.UIDatePicker
import platform.UIKit.UIDatePickerMode
import platform.UIKit.UIDatePickerStyle
import platform.UIKit.UIFont
import platform.UIKit.UILabel
import platform.UIKit.UINavigationController
import platform.UIKit.UISheetPresentationControllerDetent
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIView
import platform.UIKit.UIViewController
import platform.UIKit.navigationItem
import platform.UIKit.sheetPresentationController
import platform.UIKit.systemBackgroundColor

/** The iPhone's own way to pick a day or a time, on a sheet at the foot of the screen. */
internal object PickSheet {
    private var held: Any? = null

    fun show(
        title: String?,
        day: Boolean,
        at: NSDate,
        least: NSDate? = null,
        most: NSDate? = null,
        monday: Boolean = true,
        other: String? = null,
        otherwise: () -> Unit = {},
        gone: () -> Unit = {},
        pick: (NSDate) -> Unit,
    ) = Phone.onMain {
        val wheel = UIDatePicker()
        wheel.datePickerMode = if (day) UIDatePickerMode.UIDatePickerModeDate else UIDatePickerMode.UIDatePickerModeTime
        wheel.preferredDatePickerStyle =
            if (day) UIDatePickerStyle.UIDatePickerStyleInline else UIDatePickerStyle.UIDatePickerStyleWheels
        wheel.locale = NSLocale("en_GB")
        val calendar = NSCalendar.currentCalendar
        calendar.firstWeekday = if (monday) 2u else 1u
        wheel.calendar = calendar
        wheel.minimumDate = least
        wheel.maximumDate = most
        wheel.date = at
        wheel.translatesAutoresizingMaskIntoConstraints = false
        val page = UIViewController()
        page.title = title ?: if (day) "Pick a day" else "Pick a time"
        page.view.backgroundColor = UIColor.systemBackgroundColor
        page.view.addSubview(wheel)
        NSLayoutConstraint.activateConstraints(
            listOf(
                wheel.topAnchor.constraintEqualToAnchor(page.view.safeAreaLayoutGuide.topAnchor, 8.0),
                wheel.leadingAnchor.constraintEqualToAnchor(page.view.leadingAnchor, 16.0),
                wheel.trailingAnchor.constraintEqualToAnchor(page.view.trailingAnchor, -16.0),
            )
        )
        val sheet = UINavigationController(page)
        fun close(then: () -> Unit) =
            sheet.dismissViewControllerAnimated(true) {
                held = null
                then()
                gone()
            }
        page.navigationItem.leftBarButtonItem =
            UIBarButtonItem(primaryAction = UIAction.actionWithTitle("Cancel", null, null) { close {} })
        val done =
            UIBarButtonItem(primaryAction = UIAction.actionWithTitle("Done", null, null) { close { pick(wheel.date) } })
        page.navigationItem.rightBarButtonItems =
            if (other == null) listOf(done)
            else
                listOf(
                    done,
                    UIBarButtonItem(primaryAction = UIAction.actionWithTitle(other, null, null) { close(otherwise) }),
                )
        sheet.overrideUserInterfaceStyle = UIUserInterfaceStyle.UIUserInterfaceStyleDark
        sheet.view.tintColor = UIColor(red = 1.0, green = 210.0 / 255, blue = 63.0 / 255, alpha = 1.0)
        sheet.sheetPresentationController?.detents =
            listOf(
                if (day) UISheetPresentationControllerDetent.largeDetent()
                else UISheetPresentationControllerDetent.mediumDetent()
            )
        if (day)
            sheet.sheetPresentationController?.detents =
                listOf(
                    UISheetPresentationControllerDetent.mediumDetent(),
                    UISheetPresentationControllerDetent.largeDetent(),
                )
        held = sheet
        Phone.present(sheet)
    }
}

/** A short word at the foot of the screen that goes by itself. */
internal object Said {
    private var up: UIView? = null

    fun show(text: String, millis: Long) = Phone.onMain {
        up?.removeFromSuperview()
        val on = Phone.top().view
        val label = UILabel()
        label.text = text
        label.numberOfLines = 0
        label.textColor = UIColor.whiteColor
        label.textAlignment = NSTextAlignmentCenter
        label.font = UIFont.systemFontOfSize(14.0)
        label.translatesAutoresizingMaskIntoConstraints = false
        val box = UIView()
        box.backgroundColor = UIColor(red = 0.15, green = 0.23, blue = 0.39, alpha = 0.97)
        box.layer.cornerRadius = 18.0
        box.translatesAutoresizingMaskIntoConstraints = false
        box.userInteractionEnabled = false
        box.addSubview(label)
        on.addSubview(box)
        NSLayoutConstraint.activateConstraints(
            listOf(
                label.topAnchor.constraintEqualToAnchor(box.topAnchor, 9.0),
                label.bottomAnchor.constraintEqualToAnchor(box.bottomAnchor, -9.0),
                label.leadingAnchor.constraintEqualToAnchor(box.leadingAnchor, 18.0),
                label.trailingAnchor.constraintEqualToAnchor(box.trailingAnchor, -18.0),
                box.centerXAnchor.constraintEqualToAnchor(on.centerXAnchor),
                box.widthAnchor.constraintLessThanOrEqualToAnchor(on.widthAnchor, 0.86),
                box.bottomAnchor.constraintEqualToAnchor(on.safeAreaLayoutGuide.bottomAnchor, -28.0),
            )
        )
        up = box
        Handler()
            .postDelayed(
                {
                    UIView.animateWithDuration(0.25, { box.alpha = 0.0 }) {
                        box.removeFromSuperview()
                        if (up === box) up = null
                    }
                },
                millis,
            )
    }
}
