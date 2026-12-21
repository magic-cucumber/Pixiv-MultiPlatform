package top.kagg886.pmf2.util

import android.os.Build

public actual val Platform.Companion.current: Platform by lazy {
    val metrics = requireAndroidContext().resources.displayMetrics
    val ratio = metrics.widthPixels / metrics.heightPixels.toFloat()
    if (ratio > 1.0f) {
        Platform.Android.Pad(Build.VERSION.SDK_INT)
    } else {
        Platform.Android.Phone(Build.VERSION.SDK_INT)
    }
}
