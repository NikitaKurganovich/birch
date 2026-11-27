import SwiftUI
import UIKit
import BirchInteropShowcase

private struct UIKitUserAreaRepresentable: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UserAreaUIKitViewController {
        UserAreaUIKitViewController()
    }

    func updateUIViewController(_ uiViewController: UserAreaUIKitViewController, context: Context) {}
}

private struct CmpInteropShowcaseRepresentable: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        InteropShowcaseIos.shared.viewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

/// Unified Apple Interop Showcase combining Direct SwiftUI, UIKit, and CMP <-> Birch modes.
public struct InteropShowcaseRootView: View {
    public init() {}

    public var body: some View {
        TabView {
            UserAreaSwiftUIHostView()
                .tabItem {
                    Label("SwiftUI Direct", systemImage: "swift")
                }

            UIKitUserAreaRepresentable()
                .tabItem {
                    Label("UIKit Slot", systemImage: "uiwindow.split.2x1")
                }

            CmpInteropShowcaseRepresentable()
                .tabItem {
                    Label("CMP Interop", systemImage: "square.stack.3d.up")
                }
        }
    }
}