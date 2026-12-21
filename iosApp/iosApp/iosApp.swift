import SwiftUI
import PMFBridge

private enum AppRuntime {
    static let store = AppStore()
}

@main
struct ComposeApp: App {
    var body: some Scene {
        WindowGroup {
            ContentView(store: AppRuntime.store).ignoresSafeArea(.all)
        }
    }
}

struct ContentView: UIViewControllerRepresentable {
    let store: AppStore

    func makeUIViewController(context: Context) -> UIViewController {
        return store.appController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {
        // Updates will be handled by Compose
    }
}
