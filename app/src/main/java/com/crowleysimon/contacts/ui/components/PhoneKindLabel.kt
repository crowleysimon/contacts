package com.crowleysimon.contacts.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.crowleysimon.contacts.R
import com.crowleysimon.contacts.data.PhoneKind

@Composable
fun phoneKindLabel(kind: PhoneKind): String = stringResource(
    when (kind) {
        PhoneKind.MOBILE -> R.string.phone_mobile
        PhoneKind.HOME -> R.string.phone_home
        PhoneKind.WORK -> R.string.phone_work
        PhoneKind.FAX -> R.string.phone_fax
        PhoneKind.MAIN -> R.string.phone_main
        PhoneKind.OTHER -> R.string.phone_other
    },
)
