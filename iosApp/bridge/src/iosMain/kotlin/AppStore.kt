import platform.UIKit.UIViewController
import top.kagg886.pmf2.IosApplication

public class AppStore {
    private val app: IosApplication = IosApplication()

    public fun appController(): UIViewController = app.appController()
}
