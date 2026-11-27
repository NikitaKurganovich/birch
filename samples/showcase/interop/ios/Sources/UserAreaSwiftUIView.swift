import SwiftUI
import BirchInteropShowcase

struct UserAreaPropsEquatable: Equatable {
    var displayName: String
    var email: String
    var planName: String
    var isDark: Bool
    var isSaving: Bool
    var nativeClicks: Int

    func toKotlin() -> UserAreaProps {
        UserAreaProps(
            profile: UserProfileDto(
                id: "u-swiftui-1",
                displayName: displayName,
                email: email,
                planName: planName,
                isDark: isDark
            ),
            isSaving: isSaving,
            nativeClicks: Int32(nativeClicks)
        )
    }
}

/// Native SwiftUI View hosting Birch directly (zero UIHostingController) via
/// `BirchDirectScreenView`, injecting a native SwiftUI `Slider` + `Button`
/// directly into `NativeSlot("native-widget")`.
struct UserAreaSwiftUIHostView: View {
    @State private var props = UserAreaPropsEquatable(
        displayName: "Ada Lovelace",
        email: "ada@analytical.org",
        planName: "Pro",
        isDark: false,
        isSaving: false,
        nativeClicks: 0
    )
    @State private var sliderValue: Double = 50
    @State private var lastEvent = "Ready"

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Direct SwiftUI -> Birch -> SwiftUI")
                .font(.headline)
            Text("Host status: \(lastEvent)")
                .font(.caption)
                .foregroundColor(.secondary)

            BirchDirectScreenView(
                props: props,
                fillsParent: true,
                slots: [
                    "native-widget": AnyView(
                        VStack(alignment: .leading, spacing: 8) {
                            Text("Native SwiftUI Slider inside Birch (\(Int(sliderValue))%)")
                                .font(.caption.bold())
                            Slider(value: $sliderValue, in: 0...100)
                            Button("Native SwiftUI +1") {
                                props.nativeClicks += 1
                                lastEvent = "SwiftUI slot clicked (\(props.nativeClicks))"
                            }
                            .buttonStyle(.borderedProminent)
                        }
                        .padding(10)
                        .background(Color.blue.opacity(0.10))
                        .cornerRadius(8)
                    )
                ],
                mount: { bridge, currentProps in
                    UserAreaIos.shared.mountSwiftUI(
                        bridge: bridge,
                        props: currentProps.toKotlin(),
                        events: SwiftUIEventsAdapter(
                            onEdit: { lastEvent = "onEditProfileClick()" },
                            onBilling: { lastEvent = "onOpenBilling()" },
                            onToggleTheme: { dark in
                                props.isDark = dark
                                lastEvent = "onToggleTheme(\(dark))"
                            },
                            onLogout: { lastEvent = "onLogout()" }
                        ),
                        theme: nil,
                        deviceTheme: nil
                    )
                },
                update: { handle, next in
                    handle.update(props: next.toKotlin())
                }
            )
            .preferredColorScheme(props.isDark ? .dark : .light)
        }
        .padding()
    }

    private final class SwiftUIEventsAdapter: NSObject, UserAreaEvents {
        private let onEdit: () -> Void
        private let onBilling: () -> Void
        private let onToggle: (Bool) -> Void
        private let onSignOut: () -> Void

        init(
            onEdit: @escaping () -> Void,
            onBilling: @escaping () -> Void,
            onToggleTheme: @escaping (Bool) -> Void,
            onLogout: @escaping () -> Void
        ) {
            self.onEdit = onEdit
            self.onBilling = onBilling
            self.onToggle = onToggleTheme
            self.onSignOut = onLogout
        }

        func onEditProfileClick() { onEdit() }
        func onOpenBilling() { onBilling() }
        func onToggleTheme(dark: Bool) { onToggle(dark) }
        func onLogout() { onSignOut() }
    }
}
