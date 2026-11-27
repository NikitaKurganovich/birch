# samples/showcase/interop/ios

Unified Apple Interop Showcase exporting `BirchInteropShowcase.framework` from `:samples:showcase:interop:app` and combining native iOS + CMP interop inside `InteropShowcaseRootView`:

1. **Direct SwiftUI (`UserAreaSwiftUIView.swift`)**: `SwiftUI.View -> BirchDirectScreenView -> NativeSlot(SwiftUI.View)` without `UIHostingController`, embedding native SwiftUI `Slider` and `Button` directly inside Birch.
2. **UIKit (`UserAreaUIKitViewController.swift`)**: `UIViewController -> BirchIosHost -> NativeSlot(UIView)` with an interactive UIKit `UISlider` and `UIButton`.
3. **CMP <-> Birch (`InteropShowcaseIos.shared.viewController()`)**: Bidirectional Compose Multiplatform + `ComposeView` / `BirchView` showcase (`NativeScreenInteropDemo`, `BidirectionalInteropDemo`, `CmpHostingBirchDemo`, `EscapeHatchWidgetsDemo`).

## Build Framework

On macOS with Xcode installed:

```bash
./samples/showcase/interop/ios/build-frameworks.sh
```

Then add `samples/showcase/interop/ios/Frameworks/BirchInteropShowcase.framework`, `birch-swiftui/Sources/BirchSwiftUI.swift`, and `samples/showcase/interop/ios/Sources/*.swift` to an Xcode iOS app target and render `InteropShowcaseRootView()`.