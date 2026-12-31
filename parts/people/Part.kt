// v2026.12.31
package kue.parts

import kotlinx.cinterop.ObjCSignatureOverride
import kue.base.Permissions
import kue.base.Phone
import kue.base.toBytes
import platform.Contacts.CNAuthorizationStatusAuthorized
import platform.Contacts.CNAuthorizationStatusDenied
import platform.Contacts.CNAuthorizationStatusRestricted
import platform.Contacts.CNContact
import platform.Contacts.CNContactEmailAddressesKey
import platform.Contacts.CNContactFamilyNameKey
import platform.Contacts.CNContactFetchRequest
import platform.Contacts.CNContactGivenNameKey
import platform.Contacts.CNContactIdentifierKey
import platform.Contacts.CNContactOrganizationNameKey
import platform.Contacts.CNContactPhoneNumbersKey
import platform.Contacts.CNContactProperty
import platform.Contacts.CNContactStore
import platform.Contacts.CNContactThumbnailImageDataKey
import platform.Contacts.CNEntityType
import platform.Contacts.CNLabeledValue
import platform.Contacts.CNMutableContact
import platform.Contacts.CNPhoneNumber
import platform.ContactsUI.CNContactPickerDelegateProtocol
import platform.ContactsUI.CNContactPickerViewController
import platform.ContactsUI.CNContactViewController
import platform.ContactsUI.CNContactViewControllerDelegateProtocol
import platform.Foundation.NSPredicate
import platform.Foundation.NSString
import platform.UIKit.UIAction
import platform.UIKit.UIBarButtonItem
import platform.UIKit.UIBarButtonSystemItem
import platform.UIKit.UINavigationController
import platform.UIKit.navigationItem
import platform.darwin.NSObject

/** The people in the iPhone's contacts. */
fun people() {
    Permissions.ways["android.permission.READ_CONTACTS"] =
        Permissions.Way({ PhoneBook.allowed }, { PhoneBook.refused }, { done -> PhoneBook.ask(done) })
}

object PhoneBook {
    /** [id] stands for the iPhone's own long name for the person, which is made of letters. */
    class One(val id: Long, val name: String, val numbers: List<String>, internal val key: String)

    private val store by lazy { CNContactStore() }
    private var held: List<One>? = null

    private fun state() = CNContactStore.authorizationStatusForEntityType(CNEntityType.CNEntityTypeContacts)

    /** Allowed for everybody, or for the few people picked, which newer iPhones offer. */
    val allowed: Boolean
        get() = state().let { it == CNAuthorizationStatusAuthorized || it.toInt() == SOME }

    val refused: Boolean
        get() = state().let { it == CNAuthorizationStatusDenied || it == CNAuthorizationStatusRestricted }

    fun ask(done: (Boolean) -> Unit) =
        store.requestAccessForEntityType(CNEntityType.CNEntityTypeContacts) { yes, _ ->
            held = null
            done(yes)
        }

    /** Everyone, A to Z. Off the main thread. Read once, and again after [again]. */
    fun all(): List<One> {
        held?.let {
            return it
        }
        if (!allowed) return emptyList()
        val out = ArrayList<One>()
        val want =
            CNContactFetchRequest(
                keysToFetch =
                    listOf(
                        CNContactIdentifierKey,
                        CNContactGivenNameKey,
                        CNContactFamilyNameKey,
                        CNContactOrganizationNameKey,
                        CNContactPhoneNumbersKey,
                    )
            )
        store.enumerateContactsWithFetchRequest(want, null) { c, _ -> if (c != null) out += one(c) }
        return out.filter { it.name.isNotEmpty() }.sortedBy { it.name.lowercase() }.also { held = it }
    }

    fun again() {
        held = null
    }

    private fun one(c: CNContact): One {
        val name = (c.givenName.trim() + " " + c.familyName.trim()).trim().ifEmpty { c.organizationName.trim() }
        val numbers =
            c.phoneNumbers.mapNotNull { ((it as? CNLabeledValue)?.value as? CNPhoneNumber)?.stringValue?.trim() }
        return One(number(c.identifier), name, numbers.filter { it.isNotEmpty() }, c.identifier)
    }

    /** The same letters always come to the same number, so what is kept by number still means the same person. */
    private fun number(of: String): Long {
        var n = -0x340d631b7bdddcdbL
        for (ch in of) n = (n xor ch.code.toLong()) * 0x100000001b3L
        return n and Long.MAX_VALUE
    }

    fun person(id: Long): One? = all().firstOrNull { it.id == id }

    fun photo(id: Long): ByteArray? {
        val key = person(id)?.key ?: return null
        val c = store.unifiedContactWithIdentifier(key, listOf(CNContactThumbnailImageDataKey), null) ?: return null
        return c.thumbnailImageData?.toBytes()
    }

    /** The person's own page, as the Contacts app shows it. */
    fun show(id: Long) {
        val key = person(id)?.key ?: return
        val all = listOf(CNContactViewController.descriptorForRequiredKeys())
        val c = store.unifiedContactWithIdentifier(key, all, null) ?: return
        val page = CNContactViewController.viewControllerForContact(c)
        page.contactStore = store
        put(page)
    }

    /** The page for somebody new, with [number] in it, and what else is known of them. */
    fun add(number: String, name: String = "", email: String = "") {
        val c = CNMutableContact()
        if (number.isNotEmpty())
            c.setPhoneNumbers(
                listOf(CNLabeledValue.labeledValueWithLabel(null, CNPhoneNumber.phoneNumberWithStringValue(number)))
            )
        if (name.isNotEmpty()) {
            c.setGivenName(name.substringBeforeLast(' '))
            if (' ' in name) c.setFamilyName(name.substringAfterLast(' '))
        }
        if (email.isNotEmpty()) c.setEmailAddresses(listOf(CNLabeledValue.labeledValueWithLabel(null, email as NSString)))
        val page = CNContactViewController.viewControllerForNewContact(c)
        page.contactStore = store
        page.delegate = closes
        Phone.present(UINavigationController(page))
    }

    private fun put(page: CNContactViewController) {
        val room = UINavigationController(page)
        page.navigationItem.leftBarButtonItem =
            UIBarButtonItem(
                UIBarButtonSystemItem.UIBarButtonSystemItemDone,
                UIAction.actionWithHandler { room.dismissViewControllerAnimated(true, null) },
            )
        Phone.present(room)
    }

    private class Closes : NSObject(), CNContactViewControllerDelegateProtocol {
        override fun contactViewController(
            viewController: CNContactViewController,
            didCompleteWithContact: CNContact?,
        ) {
            again()
            viewController.dismissViewControllerAnimated(true, null)
        }
    }

    private val closes by lazy { Closes() }

    /** The page to pick one person from; [done] hears who. */
    fun pick(done: (Long) -> Unit) {
        val page = CNContactPickerViewController()
        val hears = Picks(done)
        picking = hears
        page.delegate = hears
        Phone.present(page)
    }

    private class Picks(private val done: (Long) -> Unit) : NSObject(), CNContactPickerDelegateProtocol {
        override fun contactPicker(picker: CNContactPickerViewController, didSelectContact: CNContact) {
            picking = null
            done(number(didSelectContact.identifier))
        }

        override fun contactPickerDidCancel(picker: CNContactPickerViewController) {
            picking = null
        }
    }

    /**
     * The page to pick one person with an email address from; [done] hears their name and the address. The one picked is
     * all that is handed over, so the iPhone asks for nothing.
     */
    fun pickEmail(done: (String, String) -> Unit) {
        val page = CNContactPickerViewController()
        page.displayedPropertyKeys = listOf(CNContactEmailAddressesKey)
        page.predicateForEnablingContact = NSPredicate.predicateWithFormat("emailAddresses.@count > 0", argumentArray = null)
        // Somebody with one address is picked with one tap; with more, which one is asked.
        page.predicateForSelectionOfContact = NSPredicate.predicateWithFormat("emailAddresses.@count == 1", argumentArray = null)
        val hears = Addresses(done)
        picking = hears
        page.delegate = hears
        Phone.present(page)
    }

    private class Addresses(private val done: (String, String) -> Unit) : NSObject(), CNContactPickerDelegateProtocol {
        private fun tell(c: CNContact, address: String) {
            picking = null
            if (address.isNotEmpty()) done(name(c), address)
        }

        private fun name(c: CNContact): String {
            fun of(key: String?, it: () -> String) = if (key != null && c.isKeyAvailable(key)) it().trim() else ""
            return (of(CNContactGivenNameKey) { c.givenName } + " " + of(CNContactFamilyNameKey) { c.familyName })
                .trim()
                .ifEmpty { of(CNContactOrganizationNameKey) { c.organizationName } }
        }

        @ObjCSignatureOverride
        override fun contactPicker(picker: CNContactPickerViewController, didSelectContact: CNContact) =
            tell(didSelectContact, (didSelectContact.emailAddresses.firstOrNull() as? CNLabeledValue)?.value?.toString().orEmpty().trim())

        @ObjCSignatureOverride
        override fun contactPicker(picker: CNContactPickerViewController, didSelectContactProperty: CNContactProperty) =
            tell(didSelectContactProperty.contact, didSelectContactProperty.value?.toString().orEmpty().trim())

        override fun contactPickerDidCancel(picker: CNContactPickerViewController) {
            picking = null
        }
    }

    private var picking: NSObject? = null

    private const val SOME = 4
}
