//
// BirchSwiftUI.swift
//
// SwiftUI render backend for Birch (supports both UIKit hosting and Direct SwiftUI Mode).
//
// Kotlin drives the Birch node tree (Compose runtime + applier); this file
// mirrors that tree into observable models, and SwiftUI renders real native
// views from them. Each Birch node maps to one `BirchNodeModel`; children keep
// stable identities, so SwiftUI state preservation and animations behave as in
// a hand-written SwiftUI app.
//

import SwiftUI
import UIKit

#if canImport(BirchKit)
import BirchKit
#elseif canImport(BirchInteropShowcase)
import BirchInteropShowcase
#elseif canImport(BirchExample)
import BirchExample
#endif

// MARK: - Kind constants (mirror birch.ios.swiftui.SwiftUINode)

public enum BirchKind {
    public static let root = 0
    public static let box = 1
    public static let column = 2
    public static let row = 3
    public static let scroll = 4
    public static let text = 5
    public static let button = 6
    public static let spacer = 7
    public static let lazyList = 8
    public static let lazySlot = 9
    public static let host = 10
    public static let slot = 11
    public static let switchControl = 12
    public static let checkbox = 13
    public static let radioButton = 14
    public static let image = 15
}

public enum BirchOrientation {
    public static let vertical = 0
    public static let horizontal = 1
}

public enum BirchArrangement {
    public static let spacedBy = 0
    public static let start = 1
    public static let end = 2
    public static let center = 3
    public static let spaceBetween = 4
    public static let spaceAround = 5
    public static let spaceEvenly = 6
}

public enum BirchCrossAlignment {
    public static let fill = 0
    public static let start = 1
    public static let center = 2
    public static let end = 3
}

// MARK: - Model

/// Observable snapshot of one Birch node. SwiftUI views read these published
/// properties; the bridge refreshes them on every Birch property change.
public final class BirchNodeModel: ObservableObject, Identifiable {
    public let id = UUID()
    public let kind: Int
    /// Identity bookkeeping back-reference (the Kotlin peer node).
    let kotlinNode: SwiftUINode

    @Published public var text = ""
    @Published public var fontSize: CGFloat = 17
    @Published public var fontWeightIndex = 3
    @Published public var textAlignIndex = 0
    @Published public var backgroundArgb: Int64 = -1
    @Published public var foregroundArgb: Int64 = -1
    @Published public var borderColorArgb: Int64 = -1
    @Published public var cornerRadius: CGFloat = 0
    @Published public var borderWidth: CGFloat = 0
    @Published public var opacity: Double = 1
    @Published public var gap: CGFloat = 0
    @Published public var arrangement = BirchArrangement.spacedBy
    @Published public var crossAlignment = BirchCrossAlignment.fill
    @Published public var boxAnchor = 0
    @Published public var grow: Double = 0
    @Published public var enabled = true
    @Published public var checked = false
    @Published public var selected = false
    @Published public var padding: CGFloat = 0
    @Published public var orientation = BirchOrientation.vertical
    @Published public var lazyItemCount = 0
    @Published public var lazyVersion = 0
    @Published public var scrollToTargetIndex = -1
    @Published public var scrollToVersion = 0
    @Published public var imagePath = ""
    @Published public var imageDataBase64 = ""
    @Published public var imageURL = ""
    @Published public var contentScaleIndex = 0
    @Published public var imageDescription: String?
    @Published public var hostView: UIView?
    @Published public var hostController: UIViewController?
    @Published public var slotName: String?
    @Published public var children: [BirchNodeModel] = []

    weak var bridge: BirchSwiftUIBridge?
    var onTap: (() -> Void)?
    var onCheckedChange: ((Bool) -> Void)?

    init(kind: Int, kotlinNode: SwiftUINode) {
        self.kind = kind
        self.kotlinNode = kotlinNode
    }

    /// Copies the Kotlin peer's snapshot into the published properties, only
    /// publishing when a value actually changed.
    func refresh(from node: SwiftUINode) {
        if text != node.text { text = node.text }
        let nextFontSize = CGFloat(node.fontSize)
        if fontSize != nextFontSize { fontSize = nextFontSize }
        let nextFontWeight = Int(node.fontWeight)
        if fontWeightIndex != nextFontWeight { fontWeightIndex = nextFontWeight }
        let nextTextAlign = Int(node.textAlign)
        if textAlignIndex != nextTextAlign { textAlignIndex = nextTextAlign }
        if backgroundArgb != node.backgroundArgb { backgroundArgb = node.backgroundArgb }
        if foregroundArgb != node.foregroundArgb { foregroundArgb = node.foregroundArgb }
        if borderColorArgb != node.borderColorArgb { borderColorArgb = node.borderColorArgb }
        let nextCornerRadius = CGFloat(node.cornerRadius)
        if cornerRadius != nextCornerRadius { cornerRadius = nextCornerRadius }
        let nextBorderWidth = CGFloat(node.borderWidth)
        if borderWidth != nextBorderWidth { borderWidth = nextBorderWidth }
        if opacity != node.opacity { opacity = node.opacity }
        let nextGap = CGFloat(node.gap)
        if gap != nextGap { gap = nextGap }
        let nextArrangement = Int(node.arrangement)
        if arrangement != nextArrangement { arrangement = nextArrangement }
        let nextCrossAlignment = Int(node.crossAlignment)
        if crossAlignment != nextCrossAlignment { crossAlignment = nextCrossAlignment }
        let nextBoxAnchor = Int(node.boxAnchor)
        if boxAnchor != nextBoxAnchor { boxAnchor = nextBoxAnchor }
        if grow != node.grow { grow = node.grow }
        if enabled != node.enabled { enabled = node.enabled }
        if checked != node.checked { checked = node.checked }
        if selected != node.selected { selected = node.selected }
        let nextPadding = CGFloat(node.padding)
        if padding != nextPadding { padding = nextPadding }
        let nextOrientation = Int(node.orientation)
        if orientation != nextOrientation { orientation = nextOrientation }
        let nextLazyCount = Int(node.lazyItemCount)
        if lazyItemCount != nextLazyCount { lazyItemCount = nextLazyCount }
        let nextLazyVersion = Int(node.lazyVersion)
        if lazyVersion != nextLazyVersion { lazyVersion = nextLazyVersion }
        let nextScrollTarget = Int(node.scrollToTargetIndex)
        if scrollToTargetIndex != nextScrollTarget { scrollToTargetIndex = nextScrollTarget }
        let nextScrollVersion = Int(node.scrollToVersion)
        if scrollToVersion != nextScrollVersion { scrollToVersion = nextScrollVersion }
        if hostView !== node.hostView { hostView = node.hostView }
        if hostController !== node.hostController { hostController = node.hostController }
        if slotName != node.slotName { slotName = node.slotName }
    }

    // MARK: style helpers

    func color(_ argb: Int64) -> Color? {
        guard argb >= 0 else { return nil }
        let v = UInt64(argb) & 0xFFFF_FFFF
        return Color(
            .sRGB,
            red: Double((v >> 16) & 0xFF) / 255.0,
            green: Double((v >> 8) & 0xFF) / 255.0,
            blue: Double(v & 0xFF) / 255.0,
            opacity: Double((v >> 24) & 0xFF) / 255.0
        )
    }

    var foregroundColor: Color? { color(foregroundArgb) }
    var backgroundColor: Color? { color(backgroundArgb) }
    var borderColor: Color? { color(borderColorArgb) }

    var font: Font {
        let weights: [Font.Weight] = [.thin, .ultraLight, .light, .regular, .medium, .semibold, .bold, .heavy, .black]
        let w = weights.indices.contains(fontWeightIndex) ? weights[fontWeightIndex] : .regular
        return .system(size: fontSize, weight: w)
    }

    var textAlignment: TextAlignment {
        [.leading, .center, .trailing][min(max(textAlignIndex, 0), 2)]
    }
}

// MARK: - Views

public struct BirchNodeView: View {
    @ObservedObject public var model: BirchNodeModel

    public init(model: BirchNodeModel) {
        self.model = model
    }

    public var body: some View {
        content()
            .birchPadding(model)
            .birchPaint(model)
    }

    @ViewBuilder private func content() -> some View {
        switch model.kind {
        case BirchKind.root:
            BirchStackView(model: model, vertical: true, fillsParent: model.bridge?.fillsParent ?? true)
        case BirchKind.column:
            BirchStackView(model: model, vertical: true, fillsParent: false)
        case BirchKind.row:
            BirchStackView(model: model, vertical: false, fillsParent: false)
        case BirchKind.scroll:
            ScrollView {
                BirchStackView(model: model, vertical: true, fillsParent: false)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        case BirchKind.lazyList:
            BirchLazyListView(model: model)
        case BirchKind.box:
            BirchOverlayView(model: model)
        case BirchKind.text:
            BirchTextView(model: model)
        case BirchKind.button:
            BirchButtonView(model: model)
        case BirchKind.spacer:
            Color.clear.frame(width: 0, height: 0)
        case BirchKind.host, BirchKind.slot:
            BirchHostView(model: model)
        case BirchKind.switchControl:
            BirchSwitchView(model: model)
        case BirchKind.checkbox:
            BirchCheckboxView(model: model)
        case BirchKind.radioButton:
            BirchRadioButtonView(model: model)
        case BirchKind.image:
            BirchImageView(model: model)
        default:
            Color.clear
        }
    }
}

/// Direct SwiftUI View hosting a Birch screen without `UIHostingController`.
/// Integrates natively with SwiftUI `List`, `.sheet`, `@Environment(\.colorScheme)`,
/// and reverse SwiftUI `slots` (`NativeSlot("...")`).
public struct BirchDirectScreenView<Props: Equatable>: View {
    @Environment(\.colorScheme) private var colorScheme
    @StateObject private var bridge = BirchSwiftUIBridge()
    @State private var handle: BirchScreenHandle?

    private let props: Props
    private let fillsParent: Bool
    private let slots: [String: AnyView]
    private let mountAction: (BirchSwiftUIBridge, Props) -> BirchScreenHandle
    private let updateAction: (BirchScreenHandle, Props) -> Void

    public init(
        props: Props,
        fillsParent: Bool = false,
        slots: [String: AnyView] = [:],
        mount: @escaping (BirchSwiftUIBridge, Props) -> BirchScreenHandle,
        update: @escaping (BirchScreenHandle, Props) -> Void = { handle, next in
            handle.update(props: next)
        }
    ) {
        self.props = props
        self.fillsParent = fillsParent
        self.slots = slots
        self.mountAction = mount
        self.updateAction = update
    }

    public var body: some View {
        Group {
            if let root = bridge.rootModel {
                BirchNodeView(model: root)
                    .environment(\.birchSwiftUISlots, slots)
            } else {
                Color.clear
            }
        }
        .onAppear {
            bridge.fillsParent = fillsParent
            bridge.slots = slots
            if handle == nil {
                let mounted = mountAction(bridge, props)
                mounted.setDeviceTheme(theme: colorScheme == .dark ? DeviceTheme.dark : DeviceTheme.light)
                handle = mounted
            }
        }
        .onChange(of: props) { next in
            if let handle {
                updateAction(handle, next)
            }
        }
        .onChange(of: colorScheme) { scheme in
            handle?.setDeviceTheme(theme: scheme == .dark ? DeviceTheme.dark : DeviceTheme.light)
        }
        .onDisappear {
            handle?.dispose()
            handle = nil
            bridge.reset()
        }
    }
}

/// Observes both `child` and `stack` so `child.grow` updates arriving after
/// top-down insertion (`didUpdate` after `didAttach`) trigger re-layout.
private struct BirchStackChildView: View {
    @ObservedObject var child: BirchNodeModel
    @ObservedObject var stack: BirchNodeModel
    let vertical: Bool

    var body: some View {
        BirchNodeView(model: child)
            .birchChildSizing(child: child, stack: stack, vertical: vertical)
    }
}

/// VStack/HStack with Birch arrangement packing. Children keep stable
/// identities (model UUIDs); packing spacers use deterministic slot keys.
public struct BirchStackView: View {
    @ObservedObject var model: BirchNodeModel
    let vertical: Bool
    let fillsParent: Bool

    private struct Entry: Identifiable {
        let id: String
        let view: AnyView
    }

    private var stackSpacing: CGFloat {
        model.arrangement == BirchArrangement.spacedBy ? model.gap : 0
    }

    public var body: some View {
        Group {
            if vertical {
                VStack(alignment: crossH, spacing: stackSpacing) { entries }
                    .frame(maxWidth: fillsParent ? .infinity : nil, maxHeight: fillsParent ? .infinity : nil)
            } else {
                HStack(alignment: crossV, spacing: stackSpacing) { entries }
                    .frame(maxWidth: fillsParent ? .infinity : nil, maxHeight: fillsParent ? .infinity : nil)
            }
        }
    }

    private var crossH: HorizontalAlignment {
        switch model.crossAlignment {
        case BirchCrossAlignment.fill, BirchCrossAlignment.start: return .leading
        case BirchCrossAlignment.center: return .center
        default: return .trailing
        }
    }

    private var crossV: VerticalAlignment {
        switch model.crossAlignment {
        case BirchCrossAlignment.fill, BirchCrossAlignment.start: return .top
        case BirchCrossAlignment.center: return .center
        default: return .bottom
        }
    }

    private var entries: some View {
        ForEach(packedEntries()) { $0.view }
    }

    private func packedEntries() -> [Entry] {
        var out: [Entry] = []
        var spacerSlot = 0
        func spacer(minLength: CGFloat = 0) {
            let slotId = "spacer-\(spacerSlot)"
            spacerSlot += 1
            out.append(Entry(id: slotId, view: AnyView(Spacer(minLength: minLength))))
        }
        func child(_ m: BirchNodeModel) {
            out.append(
                Entry(
                    id: m.id.uuidString,
                    view: AnyView(BirchStackChildView(child: m, stack: model, vertical: vertical))
                )
            )
        }
        switch model.arrangement {
        case BirchArrangement.end:
            spacer()
            model.children.forEach { child($0) }
        case BirchArrangement.center:
            spacer()
            model.children.forEach { child($0) }
            spacer()
        case BirchArrangement.spaceBetween:
            model.children.enumerated().forEach { i, m in
                if i > 0 { spacer() }
                child(m)
            }
        case BirchArrangement.spaceAround:
            spacer()
            model.children.enumerated().forEach { i, m in
                if i > 0 { spacer() }
                child(m)
            }
            spacer()
        case BirchArrangement.spaceEvenly:
            spacer()
            model.children.enumerated().forEach { i, m in
                if i > 0 { spacer() }
                child(m)
            }
            spacer()
        case BirchArrangement.spacedBy:
            model.children.forEach { child($0) }
        default:
            model.children.forEach { child($0) }
        }
        return out
    }
}

/// Observes `child.grow` so overlay children expand when `didUpdate` runs after `didAttach`.
private struct BirchOverlayChildView: View {
    @ObservedObject var child: BirchNodeModel

    var body: some View {
        if child.grow > 0 {
            BirchNodeView(model: child)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            BirchNodeView(model: child)
        }
    }
}

/// Box: overlay semantics — children stack and anchor per the Box alignment;
/// grow children fill both axes.
public struct BirchOverlayView: View {
    @ObservedObject var model: BirchNodeModel

    public var body: some View {
        ZStack(alignment: birch2DAlignment(model.boxAnchor)) {
            ForEach(model.children) { child in
                BirchOverlayChildView(child: child)
            }
        }
    }
}

public struct BirchLazyListView: View {
    @ObservedObject var model: BirchNodeModel

    private var spacing: CGFloat {
        model.arrangement == BirchArrangement.spacedBy ? model.gap : 0
    }

    private var vertical: Bool {
        model.orientation == BirchOrientation.vertical
    }

    private var crossH: HorizontalAlignment {
        switch model.crossAlignment {
        case BirchCrossAlignment.fill, BirchCrossAlignment.start: return .leading
        case BirchCrossAlignment.center: return .center
        default: return .trailing
        }
    }

    private var crossV: VerticalAlignment {
        switch model.crossAlignment {
        case BirchCrossAlignment.fill, BirchCrossAlignment.start: return .top
        case BirchCrossAlignment.center: return .center
        default: return .bottom
        }
    }

    public var body: some View {
        ScrollViewReader { proxy in
            ScrollView(vertical ? .vertical : .horizontal) {
                if vertical {
                    LazyVStack(alignment: crossH, spacing: spacing) {
                        lazyItems
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                } else {
                    LazyHStack(alignment: crossV, spacing: spacing) {
                        lazyItems
                    }
                    .frame(maxHeight: .infinity, alignment: .top)
                }
            }
            .onChange(of: model.scrollToVersion) { _ in
                if model.scrollToTargetIndex >= 0 && model.scrollToTargetIndex < model.lazyItemCount {
                    proxy.scrollTo(model.scrollToTargetIndex, anchor: vertical ? .top : .leading)
                }
            }
        }
    }

    private var lazyItems: some View {
        let count = max(model.lazyItemCount, 0)
        let items = (0..<count).map { index in
            BirchLazyItemID(
                index: index,
                key: model.kotlinNode.lazyItemKey(index: Int32(index))
            )
        }
        return ForEach(items) { item in
            BirchLazySlotHostView(listModel: model, index: item.index)
                .id(item.key)
        }
    }
}

private struct BirchLazyItemID: Hashable {
    let index: Int
    let key: String
}

private struct BirchLazySlotHostView: View {
    @ObservedObject var listModel: BirchNodeModel
    let index: Int

    @State private var slotModel: BirchNodeModel?
    @State private var acquiredToken: String?

    var body: some View {
        Group {
            if let sm = slotModel {
                BirchLazySlotView(
                    model: sm,
                    vertical: listModel.orientation == BirchOrientation.vertical,
                    fillCross: listModel.crossAlignment == BirchCrossAlignment.fill
                )
            } else {
                Color.clear.frame(
                    width: listModel.orientation == BirchOrientation.vertical ? nil : 48,
                    height: listModel.orientation == BirchOrientation.vertical ? 48 : nil
                )
            }
        }
        .onAppear { acquire() }
        .onChange(of: listModel.lazyVersion) { _ in
            if slotModel != nil { acquire() }
        }
        .onDisappear { release() }
    }

    private func acquire() {
        release()
        let idx32 = Int32(index)
        guard let acquisition = listModel.kotlinNode.lazyAcquireSlot(index: idx32) else { return }
        guard let resolved = listModel.bridge?.model(for: acquisition.node) else {
            listModel.kotlinNode.lazyReleaseSlot(key: acquisition.token)
            return
        }
        acquiredToken = acquisition.token
        slotModel = resolved
    }

    private func release() {
        let token = acquiredToken
        acquiredToken = nil
        slotModel = nil
        if let token {
            listModel.kotlinNode.lazyReleaseSlot(key: token)
        }
    }
}

private struct BirchLazySlotView: View {
    @ObservedObject var model: BirchNodeModel
    let vertical: Bool
    let fillCross: Bool

    var body: some View {
        Group {
            if vertical {
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(model.children) { child in
                        BirchNodeView(model: child)
                            .frame(maxWidth: fillCross ? .infinity : nil, alignment: .leading)
                    }
                }
            } else {
                HStack(alignment: .top, spacing: 0) {
                    ForEach(model.children) { child in
                        BirchNodeView(model: child)
                            .frame(maxHeight: fillCross ? .infinity : nil, alignment: .top)
                    }
                }
            }
        }
    }
}

public struct BirchTextView: View {
    @ObservedObject var model: BirchNodeModel

    public var body: some View {
        Text(model.text)
            .font(model.font)
            .multilineTextAlignment(model.textAlignment)
            .foregroundColor(model.foregroundColor)
    }
}

public struct BirchButtonView: View {
    @ObservedObject var model: BirchNodeModel

    public var body: some View {
        Button(action: { model.onTap?() }) {
            VStack(spacing: 4) {
                ForEach(model.children) { BirchNodeView(model: $0) }
            }
        }
        .buttonStyle(.plain)
        .disabled(!model.enabled)
        .opacity(model.enabled ? 1 : 0.5)
    }
}

public struct BirchSwitchView: View {
    @ObservedObject var model: BirchNodeModel

    public var body: some View {
        let binding = Binding<Bool>(
            get: { model.checked },
            set: { next in model.onCheckedChange?(next) }
        )
        Toggle("", isOn: binding)
            .labelsHidden()
            .toggleStyle(.switch)
            .tint(model.foregroundColor)
            .disabled(!model.enabled)
            .opacity(model.enabled ? 1 : 0.5)
    }
}

private struct BirchCheckboxToggleStyle: ToggleStyle {
    let tint: Color?

    func makeBody(configuration: Configuration) -> some View {
        Button(action: { configuration.isOn.toggle() }) {
            Image(systemName: configuration.isOn ? "checkmark.square.fill" : "square")
                .font(.system(size: 22))
                .foregroundColor(configuration.isOn ? (tint ?? .accentColor) : .secondary)
        }
        .buttonStyle(.plain)
    }
}

public struct BirchCheckboxView: View {
    @ObservedObject var model: BirchNodeModel

    public var body: some View {
        let binding = Binding<Bool>(
            get: { model.checked },
            set: { next in model.onCheckedChange?(next) }
        )
        #if os(macOS)
        Toggle("", isOn: binding)
            .labelsHidden()
            .toggleStyle(.checkbox)
            .tint(model.foregroundColor)
            .disabled(!model.enabled)
            .opacity(model.enabled ? 1 : 0.5)
        #else
        Toggle("", isOn: binding)
            .labelsHidden()
            .toggleStyle(BirchCheckboxToggleStyle(tint: model.foregroundColor))
            .disabled(!model.enabled)
            .opacity(model.enabled ? 1 : 0.5)
        #endif
    }
}

public struct BirchRadioButtonView: View {
    @ObservedObject var model: BirchNodeModel

    public var body: some View {
        Button(action: { model.onTap?() }) {
            Image(systemName: model.selected ? "largecircle.fill.circle" : "circle")
                .font(.system(size: 22))
                .foregroundColor(model.selected ? (model.foregroundColor ?? .accentColor) : .secondary)
        }
        .buttonStyle(.plain)
        .disabled(!model.enabled)
        .opacity(model.enabled ? 1 : 0.5)
        .accessibilityAddTraits(model.selected ? .isSelected : [])
    }
}

public struct BirchHostView: View {
    @ObservedObject var model: BirchNodeModel

    public var body: some View {
        if let slotName = model.slotName, let bridge = model.bridge {
            BirchSwiftUISlotContent(bridge: bridge, slotName: slotName)
        } else if let controller = model.hostController {
            BirchHostControllerRepresentable(controller: controller)
        } else if let view = model.hostView {
            BirchHostUIViewRepresentable(view: view)
        } else {
            Color.clear
        }
    }
}

private struct BirchSwiftUISlotsKey: EnvironmentKey {
    static let defaultValue: [String: AnyView] = [:]
}

private extension EnvironmentValues {
    var birchSwiftUISlots: [String: AnyView] {
        get { self[BirchSwiftUISlotsKey.self] }
        set { self[BirchSwiftUISlotsKey.self] = newValue }
    }
}

private struct BirchSwiftUISlotContent: View {
    @Environment(\.birchSwiftUISlots) private var envSlots
    @ObservedObject var bridge: BirchSwiftUIBridge
    let slotName: String

    var body: some View {
        if let slotView = envSlots[slotName] ?? bridge.slots[slotName] {
            slotView
        } else {
            Color.clear
        }
    }
}

private struct BirchHostUIViewRepresentable: UIViewRepresentable {
    let view: UIView

    func makeUIView(context: Context) -> UIView { view }
    func updateUIView(_ uiView: UIView, context: Context) {}
}

private struct BirchHostControllerRepresentable: UIViewControllerRepresentable {
    let controller: UIViewController

    func makeUIViewController(context: Context) -> UIViewController { controller }
    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

// MARK: - Helpers

extension View {
    @ViewBuilder
    func birchChildSizing(child: BirchNodeModel, stack: BirchNodeModel, vertical: Bool) -> some View {
        let fill = stack.crossAlignment == BirchCrossAlignment.fill
        if child.grow > 0 {
            if vertical {
                self.frame(maxWidth: fill ? .infinity : nil, maxHeight: .infinity)
                    .layoutPriority(1)
            } else {
                self.frame(maxWidth: .infinity, maxHeight: fill ? .infinity : nil)
                    .layoutPriority(1)
            }
        } else if fill {
            if vertical {
                self.frame(maxWidth: .infinity)
            } else {
                self.frame(maxHeight: .infinity)
            }
        } else {
            self
        }
    }

    @ViewBuilder
    func birchPadding(_ model: BirchNodeModel) -> some View {
        if model.padding > 0 { self.padding(model.padding) } else { self }
    }

    @ViewBuilder
    func birchPaint(_ model: BirchNodeModel) -> some View {
        let shape = RoundedRectangle(cornerRadius: model.cornerRadius)
        let painted = self
            .background(model.backgroundColor ?? .clear, in: shape)
        if model.borderWidth > 0 {
            painted.overlay(
                RoundedRectangle(cornerRadius: model.cornerRadius)
                    .strokeBorder(model.borderColor ?? .clear, lineWidth: model.borderWidth)
            )
            .opacity(model.opacity)
        } else {
            painted.opacity(model.opacity)
        }
    }
}

func birch2DAlignment(_ ordinal: Int) -> Alignment {
    let h: HorizontalAlignment
    switch ordinal % 3 {
    case 0: h = .leading
    case 1: h = .center
    default: h = .trailing
    }
    let v: VerticalAlignment
    switch ordinal / 3 {
    case 0: v = .top
    case 1: v = .center
    default: v = .bottom
    }
    return Alignment(horizontal: h, vertical: v)
}

// MARK: - Bridge

/// Swift-side implementation of the Kotlin-exported `SwiftUIBridge`.
/// Mirrors the Kotlin node tree into `BirchNodeModel`s and supports both
/// direct SwiftUI `View` hosting (`rootModel`) and legacy `UIHostingController`.
public final class BirchSwiftUIBridge: NSObject, ObservableObject, SwiftUIBridge {

    private var models: [ObjectIdentifier: BirchNodeModel] = [:]
    @Published public var rootModel: BirchNodeModel?
    @Published public var slots: [String: AnyView] = [:]
    public var fillsParent: Bool = true
    private var hostController: UIViewController?

    public func setSlot(_ name: String, view: AnyView?) {
        if let view = view {
            slots[name] = view
        } else {
            slots.removeValue(forKey: name)
        }
    }

    public func reset() {
        models.removeAll()
        rootModel = nil
    }

    public func rootContainerView() -> UIView {
        if hostController == nil {
            let model = rootModel ?? BirchNodeModel(
                kind: BirchKind.root,
                kotlinNode: SwiftUINode(kind: Int32(BirchKind.root))
            )
            let controller = UIHostingController(rootView: BirchNodeView(model: model))
            controller.view.backgroundColor = .clear
            hostController = controller
        }
        return hostController!.view
    }

    public func didCreate(node: SwiftUINode) {
        let model = BirchNodeModel(kind: Int(node.kind), kotlinNode: node)
        model.bridge = self
        model.refresh(from: node)
        if model.kind == BirchKind.button || model.kind == BirchKind.radioButton {
            let node = node
            model.onTap = { node.performClick() }
        } else if model.kind == BirchKind.switchControl || model.kind == BirchKind.checkbox {
            let node = node
            model.onCheckedChange = { next in node.performCheckedChange(value: next) }
        }
        models[ObjectIdentifier(node)] = model
        if model.kind == BirchKind.root { rootModel = model }
    }

    func model(for node: SwiftUINode) -> BirchNodeModel? {
        models[ObjectIdentifier(node)]
    }

    public func didAttach(parent: SwiftUINode, child: SwiftUINode, index: Int32) {
        guard let p = models[ObjectIdentifier(parent)],
              let c = models[ObjectIdentifier(child)] else { return }
        p.children.insert(c, at: min(Int(index), p.children.count))
    }

    public func didRemoveChildren(parent: SwiftUINode, index: Int32, count: Int32) {
        guard let p = models[ObjectIdentifier(parent)] else { return }
        let lo = max(0, min(Int(index), p.children.count))
        let hi = max(lo, min(Int(index) + Int(count), p.children.count))
        let removed = Array(p.children[lo..<hi])
        p.children.removeSubrange(lo..<hi)
        removed.forEach(purge)
    }

    public func didMoveChildren(parent: SwiftUINode, from: Int32, to: Int32, count: Int32) {
        guard let p = models[ObjectIdentifier(parent)] else { return }
        let from_ = max(0, min(Int(from), p.children.count))
        let hi = max(from_, min(Int(from) + Int(count), p.children.count))
        let moving = Array(p.children[from_..<hi])
        p.children.removeSubrange(from_..<hi)
        let target = max(0, min(Int(to), p.children.count))
        for (offset, m) in moving.enumerated() {
            p.children.insert(m, at: min(target + offset, p.children.count))
        }
    }

    public func didUpdate(node: SwiftUINode) {
        models[ObjectIdentifier(node)]?.refresh(from: node)
    }

    private func purge(_ model: BirchNodeModel) {
        models.removeValue(forKey: ObjectIdentifier(model.kotlinNode))
        model.children.forEach(purge)
    }
}


// MARK: - Image

public struct BirchImageView: View {
    @ObservedObject public var model: BirchNodeModel

    public init(model: BirchNodeModel) { self.model = model }

    private var resolvedImage: Image? {
        if let data = Data(base64Encoded: model.imageDataBase64), !data.isEmpty,
           let ui = UIImage(data: data) {
            return Image(uiImage: ui)
        }
        if !model.imagePath.isEmpty, let ui = UIImage(contentsOfFile: model.imagePath) {
            return Image(uiImage: ui)
        }
        return nil
    }

    public var body: some View {
        if let image = resolvedImage {
            image
                .resizable()
                .aspectRatio(contentMode: contentMode)
                .accessibilityLabel(model.imageDescription ?? "")
                .accessibilityHidden(model.imageDescription == nil || model.imageDescription!.isEmpty)
        } else {
            Color.clear
        }
    }

    private var contentMode: ContentMode {
        // 0 Fit, 1 Crop, 2 FillBounds, 3 Inside, 4 None (birch ContentScale.ordinal ordering)
        switch model.contentScaleIndex {
        case 1: return .fill
        default: return .fit
        }
    }
}
