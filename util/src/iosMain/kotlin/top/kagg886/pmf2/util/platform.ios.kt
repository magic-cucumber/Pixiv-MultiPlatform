package top.kagg886.pmf2.util

import platform.UIKit.UIDevice
import platform.UIKit.UIUserInterfaceIdiomPad
import platform.UIKit.UIUserInterfaceIdiomPhone

public actual val Platform.Companion.current: Platform by lazy {
    val idiom = UIDevice.currentDevice.userInterfaceIdiom
    when (idiom) {
        UIUserInterfaceIdiomPhone -> Platform.Apple.IPhoneOS
        UIUserInterfaceIdiomPad -> Platform.Apple.IPadOS
        else -> error("unknown platform")
    }
}
