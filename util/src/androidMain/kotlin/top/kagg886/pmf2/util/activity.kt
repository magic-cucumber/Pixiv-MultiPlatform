package top.kagg886.pmf2.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

public fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
