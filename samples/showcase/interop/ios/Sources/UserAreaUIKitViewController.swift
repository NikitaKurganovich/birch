import UIKit
import BirchInteropShowcase

/// Native UIKit ViewController hosting Birch's shared `UserAreaScreen`,
/// embedding a native UIKit `UISlider` + `UIButton` into `NativeSlot("native-widget")`.
final class UserAreaUIKitViewController: UIViewController {

    private var birchHost: BirchIosHost<UserAreaProps>?
    private var nativeClicks = 0
    private var isDark = false
    private var isSaving = false

    private let statusLabel = UILabel()

    override func viewDidLoad() {
        super.viewDidLoad()
        title = "UIKit -> Birch -> UIKit"
        view.backgroundColor = .systemBackground

        statusLabel.font = .preferredFont(forTextStyle: .footnote)
        statusLabel.text = "Host status: Ready"
        statusLabel.translatesAutoresizingMaskIntoConstraints = false

        let host = UserAreaIos.shared.mountUIKit(
            props: makeProps(),
            events: EventsAdapter(owner: self),
            theme: nil,
            deviceTheme: nil,
            slots: [
                "native-widget": { [weak self] in
                    self?.buildNativeSlotCard() ?? UIView()
                }
            ]
        )
        birchHost = host
        host.view.translatesAutoresizingMaskIntoConstraints = false

        view.addSubview(statusLabel)
        view.addSubview(host.view)

        NSLayoutConstraint.activate([
            statusLabel.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor, constant: 8),
            statusLabel.leadingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.leadingAnchor, constant: 16),
            statusLabel.trailingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.trailingAnchor, constant: -16),

            host.view.topAnchor.constraint(equalTo: statusLabel.bottomAnchor, constant: 8),
            host.view.leadingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.leadingAnchor),
            host.view.trailingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.trailingAnchor),
            host.view.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor),
        ])
    }

    private func makeProps() -> UserAreaProps {
        UserAreaProps(
            profile: UserProfileDto(
                id: "u-ios-1",
                displayName: "Ada Lovelace",
                email: "ada@analytical.org",
                planName: "Pro",
                isDark: isDark
            ),
            isSaving: isSaving,
            nativeClicks: Int32(nativeClicks)
        )
    }

    private func syncProps() {
        overrideUserInterfaceStyle = isDark ? .dark : .light
        birchHost?.update(props: makeProps())
    }

    private func buildNativeSlotCard() -> UIView {
        let card = UIStackView()
        card.axis = .vertical
        card.spacing = 8
        card.isLayoutMarginsRelativeArrangement = true
        card.layoutMargins = UIEdgeInsets(top: 10, left: 10, bottom: 10, right: 10)
        card.backgroundColor = UIColor.systemBlue.withAlphaComponent(0.10)
        card.layer.cornerRadius = 8

        let label = UILabel()
        label.text = "Native UIKit UISlider & UIButton inside Birch"
        label.font = .systemFont(ofSize: 13, weight: .semibold)

        let slider = UISlider()
        slider.minimumValue = 0
        slider.maximumValue = 100
        slider.value = 50

        let button = UIButton(type: .system)
        button.setTitle("Native UIKit +1", for: .normal)
        button.addAction(UIAction { [weak self] _ in
            guard let self else { return }
            self.nativeClicks += 1
            self.statusLabel.text = "Host status: UIKit slot clicked (\(self.nativeClicks))"
            self.syncProps()
        }, for: .touchUpInside)

        card.addArrangedSubview(label)
        card.addArrangedSubview(slider)
        card.addArrangedSubview(button)
        return card
    }

    deinit {
        birchHost?.dispose()
    }

    private final class EventsAdapter: NSObject, UserAreaEvents {
        weak var owner: UserAreaUIKitViewController?

        init(owner: UserAreaUIKitViewController) {
            self.owner = owner
        }

        func onEditProfileClick() {
            owner?.statusLabel.text = "Host status: onEditProfileClick()"
        }

        func onOpenBilling() {
            owner?.statusLabel.text = "Host status: onOpenBilling()"
        }

        func onToggleTheme(dark: Bool) {
            owner?.isDark = dark
            owner?.statusLabel.text = "Host status: onToggleTheme(\(dark))"
            owner?.syncProps()
        }

        func onLogout() {
            owner?.statusLabel.text = "Host status: onLogout()"
        }
    }
}
