package com.crowleysimon.contacts.data

import android.provider.ContactsContract.CommonDataKinds.Phone

/** The label vocabulary the detail screen shows for a phone number. */
enum class PhoneKind { MOBILE, HOME, WORK, FAX, MAIN, OTHER }

object PhoneLabels {
    fun kind(type: Int): PhoneKind = when (type) {
        Phone.TYPE_MOBILE, Phone.TYPE_WORK_MOBILE -> PhoneKind.MOBILE
        Phone.TYPE_HOME -> PhoneKind.HOME
        Phone.TYPE_WORK -> PhoneKind.WORK
        Phone.TYPE_FAX_HOME, Phone.TYPE_FAX_WORK, Phone.TYPE_OTHER_FAX -> PhoneKind.FAX
        Phone.TYPE_MAIN, Phone.TYPE_COMPANY_MAIN -> PhoneKind.MAIN
        else -> PhoneKind.OTHER
    }
}
