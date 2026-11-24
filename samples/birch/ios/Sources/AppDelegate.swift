// The iOS shell for Birch's shared CounterApp.
//
// Open `samples/birch/ios/BirchExample.xcodeproj`. Its first build phase runs
// `build-frameworks.sh`, which asks Gradle for the `BirchExample` framework (built from the `:samples:birch:app` module)
// (the shared UI plus the UIKit renderer) for the SDK Xcode is targeting.

import UIKit
import BirchExample

@main
class AppDelegate: UIResponder, UIApplicationDelegate {

    var window: UIWindow?

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
    ) -> Bool {
        let window = UIWindow(frame: UIScreen.main.bounds)
        window.rootViewController = BirchViewController()
        window.makeKeyAndVisible()
        self.window = window
        return true
    }
}

/// Hosts the shared Birch `CounterApp` inside a UIKit hierarchy.
final class BirchViewController: UIViewController {

    private var birchHost: BirchKitHost?

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .systemBackground

        // `CounterApp` is a Kotlin @Composable, so the framework exposes
        // `BirchExampleApp` as the Swift-callable entry point.
        let host = BirchExampleApp.shared.start()
        host.view.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(host.view)
        NSLayoutConstraint.activate([
            host.view.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor),
            host.view.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor),
            host.view.leadingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.leadingAnchor),
            host.view.trailingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.trailingAnchor),
        ])
        birchHost = host
    }

    deinit {
        birchHost?.dispose()
    }
}
