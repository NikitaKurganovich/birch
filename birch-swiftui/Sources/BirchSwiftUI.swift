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

import CoreGraphics
import CoreText
import SwiftUI
import UIKit

#if canImport(BirchKit)
import BirchKit
#elseif canImport(BirchInteropShowcase)
import BirchInteropShowcase
#elseif canImport(BirchExample)
import BirchExample
#endif

// MARK: - Kind constants (mirror dev.babananick.birch.ios.swiftui.SwiftUINode)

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
    public static let dialog = 16
    public static let bottomSheet = 17
    public static let popup = 18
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
    @Published public var fontKind = 0
    @Published public var fontFamilyName = ""
    @Published public var fontDataBase64 = ""
    @Published public var fontFilePath = ""
    @Published public var fontHandle: UIFont?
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
    @Published public var paddingStart: CGFloat = 0
    @Published public var paddingTop: CGFloat = 0
    @Published public var paddingEnd: CGFloat = 0
    @Published public var paddingBottom: CGFloat = 0
    @Published public var absolutePaddingLeft: CGFloat = 0
    @Published public var absolutePaddingTop: CGFloat = 0
    @Published public var absolutePaddingRight: CGFloat = 0
    @Published public var absolutePaddingBottom: CGFloat = 0
    @Published public var scaleX: CGFloat = 1
    @Published public var scaleY: CGFloat = 1
    @Published public var width: CGFloat = -1
    @Published public var height: CGFloat = -1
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
    @Published public var decodedImage: UIImage?
    /// Last-synced platform image handle. `decodedImage` also holds decoded
    /// base64/path images, so the handle needs its own field: comparing
    /// `decodedImage` against the node handle re-decoded (and blanked) every
    /// non-handle image on each sync.
    var handleImage: UIImage?
    @Published public var overlayPresented = false
    @Published public var overlayProgress: Double = 0
    @Published public var overlayModal = true
    @Published public var overlayDismissOnOutsideClick = true
    @Published public var overlayScrimArgb: Int64 = -1
    @Published public var overlayAlignment = 4
    @Published public var overlayDetent = 0
    @Published public var overlayOffsetX: CGFloat = 0
    @Published public var overlayOffsetY: CGFloat = 0
    @Published public var overlayTransformAlpha: Double = 1
    @Published public var overlayTransformScale: CGFloat = 1
    @Published public var overlayTransformSlideY: CGFloat = 0
    @Published public var hostView: UIView?
    @Published public var hostController: UIViewController?
    @Published public var slotName: String?
    @Published public var children: [BirchNodeModel] = []

    weak var bridge: BirchSwiftUIBridge?
    var onTap: (() -> Void)?
    var onCheckedChange: ((Bool) -> Void)?
    private var imageDecodeWorkItem: DispatchWorkItem?

    var isOverlayKind: Bool {
        kind == BirchKind.dialog || kind == BirchKind.bottomSheet || kind == BirchKind.popup
    }

    var isActiveOverlay: Bool {
        isOverlayKind && (overlayPresented || overlayProgress > 0.001)
    }

    var containsActiveOverlay: Bool {
        isActiveOverlay || children.contains { $0.containsActiveOverlay }
    }

    var overlayScrimColor: Color? { color(overlayScrimArgb) }

    init(kind: Int, kotlinNode: SwiftUINode) {
        self.kind = kind
        self.kotlinNode = kotlinNode
    }

    func cancelPendingImageDecode() {
        imageDecodeWorkItem?.cancel()
        imageDecodeWorkItem = nil
    }

    /// Copies the Kotlin peer's snapshot into the published properties, only
    /// publishing when a value actually changed.
    func refresh(from node: SwiftUINode) {
        if backgroundArgb != node.backgroundArgb { backgroundArgb = node.backgroundArgb }
        if foregroundArgb != node.foregroundArgb { foregroundArgb = node.foregroundArgb }
        if borderColorArgb != node.borderColorArgb { borderColorArgb = node.borderColorArgb }
        let nextCornerRadius = CGFloat(node.cornerRadius)
        if cornerRadius != nextCornerRadius { cornerRadius = nextCornerRadius }
        let nextBorderWidth = CGFloat(node.borderWidth)
        if borderWidth != nextBorderWidth { borderWidth = nextBorderWidth }
        if opacity != node.opacity { opacity = node.opacity }
        if grow != node.grow { grow = node.grow }
        let nextPadding = CGFloat(node.padding)
        if padding != nextPadding { padding = nextPadding }
        let nextPaddingStart = CGFloat(node.paddingStart)
        if paddingStart != nextPaddingStart { paddingStart = nextPaddingStart }
        let nextPaddingTop = CGFloat(node.paddingTop)
        if paddingTop != nextPaddingTop { paddingTop = nextPaddingTop }
        let nextPaddingEnd = CGFloat(node.paddingEnd)
        if paddingEnd != nextPaddingEnd { paddingEnd = nextPaddingEnd }
        let nextPaddingBottom = CGFloat(node.paddingBottom)
        if paddingBottom != nextPaddingBottom { paddingBottom = nextPaddingBottom }
        let nextAbsolutePaddingLeft = CGFloat(node.absolutePaddingLeft)
        if absolutePaddingLeft != nextAbsolutePaddingLeft { absolutePaddingLeft = nextAbsolutePaddingLeft }
        let nextAbsolutePaddingTop = CGFloat(node.absolutePaddingTop)
        if absolutePaddingTop != nextAbsolutePaddingTop { absolutePaddingTop = nextAbsolutePaddingTop }
        let nextAbsolutePaddingRight = CGFloat(node.absolutePaddingRight)
        if absolutePaddingRight != nextAbsolutePaddingRight { absolutePaddingRight = nextAbsolutePaddingRight }
        let nextAbsolutePaddingBottom = CGFloat(node.absolutePaddingBottom)
        if absolutePaddingBottom != nextAbsolutePaddingBottom { absolutePaddingBottom = nextAbsolutePaddingBottom }
        let nextScaleX = CGFloat(node.scaleX)
        if scaleX != nextScaleX { scaleX = nextScaleX }
        let nextScaleY = CGFloat(node.scaleY)
        if scaleY != nextScaleY { scaleY = nextScaleY }
        let nextWidth = CGFloat(node.width)
        if width != nextWidth { width = nextWidth }
        let nextHeight = CGFloat(node.height)
        if height != nextHeight { height = nextHeight }

        // A node's kind is fixed. Keep unrelated strings and handles on the Kotlin side.
        switch kind {
        case BirchKind.text:
            refreshText(node)
        case BirchKind.image:
            refreshImage(node)
        case BirchKind.column, BirchKind.row, BirchKind.scroll, BirchKind.lazyList:
            let nextGap = CGFloat(node.gap)
            if gap != nextGap { gap = nextGap }
            let nextArrangement = Int(node.arrangement)
            if arrangement != nextArrangement { arrangement = nextArrangement }
            let nextCrossAlignment = Int(node.crossAlignment)
            if crossAlignment != nextCrossAlignment { crossAlignment = nextCrossAlignment }
            if kind == BirchKind.lazyList { refreshLazyList(node) }
        case BirchKind.box:
            let nextBoxAnchor = Int(node.boxAnchor)
            if boxAnchor != nextBoxAnchor { boxAnchor = nextBoxAnchor }
        case BirchKind.button, BirchKind.switchControl, BirchKind.checkbox, BirchKind.radioButton:
            if enabled != node.enabled { enabled = node.enabled }
            if checked != node.checked { checked = node.checked }
            if selected != node.selected { selected = node.selected }
        case BirchKind.host, BirchKind.slot:
            if hostView !== node.hostView { hostView = node.hostView }
            if hostController !== node.hostController { hostController = node.hostController }
            if slotName != node.slotName { slotName = node.slotName }
        case BirchKind.dialog, BirchKind.bottomSheet, BirchKind.popup:
            refreshOverlay(node)
        default:
            break
        }
    }

    private func refreshText(_ node: SwiftUINode) {
        if text != node.text { text = node.text }
        let nextFontSize = CGFloat(node.fontSize)
        let fontSizeChanged = fontSize != nextFontSize
        if fontSizeChanged { fontSize = nextFontSize }
        let nextFontWeight = Int(node.fontWeight)
        let fontWeightChanged = fontWeightIndex != nextFontWeight
        if fontWeightChanged { fontWeightIndex = nextFontWeight }
        let nextTextAlign = Int(node.textAlign)
        if textAlignIndex != nextTextAlign { textAlignIndex = nextTextAlign }
        let nextFontKind = Int(node.fontKind)
        let fontKindChanged = fontKind != nextFontKind
        if fontKindChanged { fontKind = nextFontKind }
        let fontFamilyChanged = fontFamilyName != node.fontFamilyName
        if fontFamilyChanged { fontFamilyName = node.fontFamilyName }
        let nextFontData = node.fontDataBase64
        let fontDataChanged = fontDataBase64 != nextFontData
        if fontDataChanged { fontDataBase64 = nextFontData }
        let fontFileChanged = fontFilePath != node.fontFilePath
        if fontFileChanged { fontFilePath = node.fontFilePath }
        let fontHandleChanged = fontHandle !== node.fontHandle
        if fontHandleChanged { fontHandle = node.fontHandle }
        if fontSizeChanged || fontWeightChanged || fontKindChanged || fontFamilyChanged || fontDataChanged || fontFileChanged || fontHandleChanged {
            updateResolvedFont()
        }
    }

    private func refreshLazyList(_ node: SwiftUINode) {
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
    }

    private func refreshImage(_ node: SwiftUINode) {
        let nextHandle = node.imageHandle
        let nextB64 = node.imageDataBase64
        let nextPath = node.imagePath
        let handleChanged = handleImage !== nextHandle
        if handleChanged { handleImage = nextHandle }
        let imageSourceChanged = imageDataBase64 != nextB64 || imagePath != nextPath || handleChanged
        if imageDataBase64 != nextB64 { imageDataBase64 = nextB64 }
        if imagePath != nextPath { imagePath = nextPath }
        if handleChanged { decodedImage = nextHandle }
        if imageURL != node.imageURL { imageURL = node.imageURL }
        let nextContentScale = Int(node.contentScaleIndex)
        if contentScaleIndex != nextContentScale { contentScaleIndex = nextContentScale }
        if imageDescription != node.imageDescription { imageDescription = node.imageDescription }

        if imageSourceChanged {
            cancelPendingImageDecode()
            if nextB64.isEmpty && nextPath.isEmpty {
                if handleImage == nil && decodedImage != nil { decodedImage = nil }
            } else {
                let workItem = DispatchWorkItem { [weak self] in
                    let decoded: UIImage?
                    if !nextB64.isEmpty, let data = Data(base64Encoded: nextB64), !data.isEmpty {
                        decoded = UIImage(data: data)
                    } else if !nextPath.isEmpty {
                        decoded = Self.loadImage(namedOrAtPath: nextPath)
                    } else {
                        decoded = nil
                    }
                    DispatchQueue.main.async {
                        guard let self else { return }
                        guard self.imageDataBase64 == nextB64 && self.imagePath == nextPath else { return }
                        self.decodedImage = decoded
                    }
                }
                imageDecodeWorkItem = workItem
                DispatchQueue.global(qos: .userInitiated).async(execute: workItem)
            }
        }
    }

    private func refreshOverlay(_ node: SwiftUINode) {
        let wasActive = isActiveOverlay
        if overlayPresented != node.overlayPresented { overlayPresented = node.overlayPresented }
        if overlayProgress != node.overlayProgress { overlayProgress = node.overlayProgress }
        if overlayModal != node.overlayModal { overlayModal = node.overlayModal }
        if overlayDismissOnOutsideClick != node.overlayDismissOnOutsideClick {
            overlayDismissOnOutsideClick = node.overlayDismissOnOutsideClick
        }
        if overlayScrimArgb != node.overlayScrimArgb { overlayScrimArgb = node.overlayScrimArgb }
        let nextOverlayAlignment = Int(node.overlayAlignment)
        if overlayAlignment != nextOverlayAlignment { overlayAlignment = nextOverlayAlignment }
        let nextOverlayDetent = Int(node.overlayDetent)
        if overlayDetent != nextOverlayDetent { overlayDetent = nextOverlayDetent }
        let nextOverlayOffsetX = CGFloat(node.overlayOffsetX)
        if overlayOffsetX != nextOverlayOffsetX { overlayOffsetX = nextOverlayOffsetX }
        let nextOverlayOffsetY = CGFloat(node.overlayOffsetY)
        if overlayOffsetY != nextOverlayOffsetY { overlayOffsetY = nextOverlayOffsetY }
        if overlayTransformAlpha != node.overlayTransformAlpha { overlayTransformAlpha = node.overlayTransformAlpha }
        let nextScale = CGFloat(node.overlayTransformScale)
        if overlayTransformScale != nextScale { overlayTransformScale = nextScale }
        let nextSlideY = CGFloat(node.overlayTransformSlideY)
        if overlayTransformSlideY != nextSlideY { overlayTransformSlideY = nextSlideY }
        if wasActive != isActiveOverlay { bridge?.syncOverlays() }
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

    private var resolvedFont: Font = .system(size: 17, weight: .regular)
    private var customFontCache: Font?
    private var customFontCacheKey = ""

    private static func loadImage(namedOrAtPath pathOrName: String) -> UIImage? {
        if let fileImage = UIImage(contentsOfFile: pathOrName) {
            return fileImage
        }
        if let mainImage = UIImage(named: pathOrName) {
            return mainImage
        }
        for bundle in Bundle.allBundles + Bundle.allFrameworks {
            if let bundleImage = UIImage(named: pathOrName, in: bundle, compatibleWith: nil) {
                return bundleImage
            }
        }
        return nil
    }

    private static func fnv1a(_ bytes: some Sequence<UInt8>) -> UInt64 {
        var hash: UInt64 = 0xcbf2_9ce4_8422_2325
        for byte in bytes {
            hash ^= UInt64(byte)
            hash = hash &* 0x100_0000_01b3
        }
        return hash
    }

    private static let registeredGraphicsFontLock = NSLock()
    private static var registeredGraphicsFontKeys: Set<String> = []

    /// Registers a graphics font into CoreText once per content digest so
    /// `Font.custom(name:)` resolves instead of silently falling back to the
    /// system font (`CTFontCreateWithGraphicsFont` alone never registers).
    private static func registerGraphicsFont(_ cgFont: CGFont, key: String) {
        registeredGraphicsFontLock.lock()
        defer { registeredGraphicsFontLock.unlock() }
        guard !registeredGraphicsFontKeys.contains(key) else { return }
        var error: Unmanaged<CFError>?
        if CTFontManagerRegisterGraphicsFont(cgFont, &error) {
            registeredGraphicsFontKeys.insert(key)
        } else if let cfError = error?.takeRetainedValue(),
                  (CFErrorGetDomain(cfError) as String?) == (kCTFontManagerErrorDomain as String),
                  CFErrorGetCode(cfError) == CTFontManagerError.alreadyRegistered.rawValue {
            registeredGraphicsFontKeys.insert(key)
        }
    }

    var font: Font { resolvedFont }

    private func updateResolvedFont() {
        let weights: [Font.Weight] = [.thin, .ultraLight, .light, .regular, .medium, .semibold, .bold, .heavy, .black]
        let w = weights.indices.contains(fontWeightIndex) ? weights[fontWeightIndex] : .regular
        switch fontKind {
        case 1:
            resolvedFont = .system(size: fontSize, weight: w, design: .serif)
        case 2:
            resolvedFont = .system(size: fontSize, weight: w, design: .monospaced)
        case 3:
            resolvedFont = fontFamilyName.isEmpty ? .system(size: fontSize, weight: w) : .custom(fontFamilyName, size: fontSize)
        case 4, 5:
            let source = fontKind == 4 ? fontDataBase64 : fontFilePath
            let contentDigest = "kind\(fontKind)|\(source.count)|\(Self.fnv1a(source.utf8))"
            let cacheKey = "\(contentDigest)|\(fontSize)"
            if customFontCacheKey != cacheKey || customFontCache == nil {
                customFontCacheKey = cacheKey
                customFontCache = customFontFromData(registrationKey: contentDigest) ?? .system(size: fontSize, weight: w)
            }
            resolvedFont = customFontCache ?? .system(size: fontSize, weight: w)
        case 6:
            if let handle = fontHandle {
                resolvedFont = Font(handle.withSize(fontSize) as CTFont)
            } else {
                resolvedFont = .system(size: fontSize, weight: w)
            }
        default:
            resolvedFont = .system(size: fontSize, weight: w)
        }
    }

    private func customFontFromData(registrationKey: String) -> Font? {
        let data: Data?
        if fontKind == 4 {
            data = Data(base64Encoded: fontDataBase64)
        } else {
            data = try? Data(contentsOf: URL(fileURLWithPath: fontFilePath))
        }
        guard let data, !data.isEmpty,
              let provider = CGDataProvider(data: data as CFData),
              let cgFont = CGFont(provider) else { return nil }
        Self.registerGraphicsFont(cgFont, key: registrationKey)
        let ctFont = CTFontCreateWithGraphicsFont(cgFont, fontSize, nil, nil)
        return Font(ctFont)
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

    @ViewBuilder
    public var body: some View {
        if model.isOverlayKind {
            EmptyView()
        } else if model.kind == BirchKind.root {
            ZStack {
                content()
                    .birchPadding(model)
                    .birchSize(model)
                    .birchPaint(model)
                    .birchScale(model)
                if let bridge = model.bridge {
                    BirchRootOverlayLayer(bridge: bridge)
                }
            }
        } else {
            content()
                .birchPadding(model)
                .birchSize(model)
                .birchPaint(model)
                .birchScale(model)
        }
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
            Color.clear.frame(
                width: model.width >= 0 ? model.width : 0,
                height: model.height >= 0 ? model.height : 0
            )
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
        case BirchKind.dialog, BirchKind.bottomSheet, BirchKind.popup:
            EmptyView()
        default:
            Color.clear
        }
    }
}

private final class BirchDirectScreenOwner: ObservableObject {
    let bridge = BirchSwiftUIBridge()
    var handle: BirchScreenHandle?
    private var isDisposed = false

    func dispose() {
        guard !isDisposed else { return }
        isDisposed = true
        handle?.dispose()
        handle = nil
        bridge.reset()
    }

    deinit {
        guard !isDisposed else { return }
        let handleToDispose = handle
        let bridgeToReset = bridge
        isDisposed = true
        handle = nil
        if Thread.isMainThread {
            handleToDispose?.dispose()
            bridgeToReset.reset()
        } else {
            DispatchQueue.main.async {
                handleToDispose?.dispose()
                bridgeToReset.reset()
            }
        }
    }
}

/// Direct SwiftUI View hosting a Birch screen without `UIHostingController`.
/// Integrates natively with SwiftUI `List`, `.sheet`, `@Environment(\.colorScheme)`,
/// and reverse SwiftUI `slots` (`NativeSlot("...")`).
public struct BirchDirectScreenView<Props: Equatable>: View {
    @Environment(\.colorScheme) private var colorScheme
    @StateObject private var owner = BirchDirectScreenOwner()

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
        BirchDirectScreenContentView(
            bridge: owner.bridge,
            slots: slots
        )
        .onAppear {
            owner.bridge.fillsParent = fillsParent
            owner.bridge.slots = slots
            if owner.handle == nil {
                let mounted = mountAction(owner.bridge, props)
                mounted.setDeviceTheme(theme: colorScheme == .dark ? DeviceTheme.dark : DeviceTheme.light)
                owner.handle = mounted
            }
        }
        .onChange(of: props) { next in
            if let handle = owner.handle {
                updateAction(handle, next)
            }
        }
        .onChange(of: colorScheme) { scheme in
            owner.handle?.setDeviceTheme(theme: scheme == .dark ? DeviceTheme.dark : DeviceTheme.light)
        }
    }
}

private struct BirchDirectScreenContentView: View {
    @ObservedObject var bridge: BirchSwiftUIBridge
    let slots: [String: AnyView]

    var body: some View {
        Group {
            if let root = bridge.rootModel {
                BirchNodeView(model: root)
                    .environment(\.birchSwiftUISlots, slots)
            } else {
                Color.clear
            }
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
        let visibleChildren = model.children.filter { !$0.isOverlayKind }
        switch model.arrangement {
        case BirchArrangement.end:
            spacer()
            visibleChildren.forEach { child($0) }
        case BirchArrangement.center:
            spacer()
            visibleChildren.forEach { child($0) }
            spacer()
        case BirchArrangement.spaceBetween:
            visibleChildren.enumerated().forEach { i, m in
                if i > 0 { spacer() }
                child(m)
            }
        case BirchArrangement.spaceAround:
            spacer()
            visibleChildren.enumerated().forEach { i, m in
                if i > 0 { spacer() }
                child(m)
            }
            spacer()
        case BirchArrangement.spaceEvenly:
            spacer()
            visibleChildren.enumerated().forEach { i, m in
                if i > 0 { spacer() }
                child(m)
            }
            spacer()
        case BirchArrangement.spacedBy:
            visibleChildren.forEach { child($0) }
        default:
            visibleChildren.forEach { child($0) }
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
        let visibleChildren = model.children.filter { !$0.isOverlayKind }
        ZStack(alignment: birch2DAlignment(model.boxAnchor)) {
            ForEach(visibleChildren) { child in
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
                    let targetKey = model.kotlinNode.lazyItemKey(index: Int32(model.scrollToTargetIndex))
                    proxy.scrollTo(targetKey, anchor: vertical ? .top : .leading)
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
                .id(item.id)
        }
    }
}

private struct BirchLazyItemID: Identifiable, Hashable {
    let index: Int
    let key: String
    var id: String { key }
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
        .onChange(of: index) { _ in acquire() }
        .onChange(of: listModel.lazyVersion) { _ in
            if slotModel != nil { acquire() }
        }
        .onDisappear { release() }
    }

    private func acquire() {
        let previousToken = acquiredToken
        let idx32 = Int32(index)
        guard let acquisition = listModel.kotlinNode.lazyAcquireSlot(index: idx32) else {
            release()
            return
        }
        guard let resolved = listModel.bridge?.model(for: acquisition.node) else {
            listModel.kotlinNode.lazyReleaseSlot(key: acquisition.token)
            if previousToken != nil && previousToken != acquisition.token {
                release()
            }
            return
        }
        acquiredToken = acquisition.token
        slotModel = resolved
        if let prev = previousToken, prev != acquisition.token {
            listModel.kotlinNode.lazyReleaseSlot(key: prev)
        }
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

    func birchPadding(_ model: BirchNodeModel) -> some View {
        self.modifier(BirchPaddingModifier(model: model))
    }

    @ViewBuilder
    func birchSize(_ model: BirchNodeModel) -> some View {
        if model.kind == BirchKind.spacer {
            self
        } else if model.width >= 0 || model.height >= 0 {
            self.frame(
                width: model.width >= 0 ? model.width : nil,
                height: model.height >= 0 ? model.height : nil
            )
        } else {
            self
        }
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

    @ViewBuilder
    func birchScale(_ model: BirchNodeModel) -> some View {
        if model.scaleX != 1 || model.scaleY != 1 {
            self.scaleEffect(x: model.scaleX, y: model.scaleY, anchor: .center)
        } else {
            self
        }
    }
}

private struct BirchPaddingModifier: ViewModifier {
    @Environment(\.layoutDirection) private var layoutDirection
    @ObservedObject var model: BirchNodeModel

    private func edge(_ logical: CGFloat, _ physical: CGFloat) -> CGFloat {
        min(logical + physical, CGFloat(Float.greatestFiniteMagnitude))
    }

    func body(content: Content) -> some View {
        let rtl = layoutDirection == .rightToLeft
        return content.padding(EdgeInsets(
            top: edge(model.paddingTop, model.absolutePaddingTop),
            leading: edge(model.paddingStart, rtl ? model.absolutePaddingRight : model.absolutePaddingLeft),
            bottom: edge(model.paddingBottom, model.absolutePaddingBottom),
            trailing: edge(model.paddingEnd, rtl ? model.absolutePaddingLeft : model.absolutePaddingRight)
        ))
    }
}

func birch2DAlignment(_ ordinal: Int) -> SwiftUI.Alignment {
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
    return SwiftUI.Alignment(horizontal: h, vertical: v)
}

// MARK: - Bridge

/// Swift-side implementation of the Kotlin-exported `SwiftUIBridge`.
/// Mirrors the Kotlin node tree into `BirchNodeModel`s and supports both
/// direct SwiftUI `View` hosting (`rootModel`) and legacy `UIHostingController`.
public final class BirchSwiftUIBridge: NSObject, ObservableObject, SwiftUIBridge {

    private var models: [ObjectIdentifier: BirchNodeModel] = [:]
    // Conservative until reset, including temporarily detached movable content.
    private var mayHaveOverlays = false
    @Published public var rootModel: BirchNodeModel?
    @Published public var activeOverlays: [BirchNodeModel] = []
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
        models.values.forEach { $0.cancelPendingImageDecode() }
        models.removeAll()
        mayHaveOverlays = false
        rootModel = nil
        if !activeOverlays.isEmpty {
            activeOverlays = []
        }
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
        let key = ObjectIdentifier(node)
        if let existing = models[key] {
            existing.refresh(from: node)
            if existing.kind == BirchKind.root && rootModel !== existing {
                rootModel = existing
                syncOverlays()
            }
            return
        }
        let model = BirchNodeModel(kind: Int(node.kind), kotlinNode: node)
        model.refresh(from: node)
        model.bridge = self
        if model.kind == BirchKind.button || model.kind == BirchKind.radioButton {
            let node = node
            model.onTap = { node.performClick() }
        } else if model.kind == BirchKind.switchControl || model.kind == BirchKind.checkbox {
            let node = node
            model.onCheckedChange = { next in node.performCheckedChange(value: next) }
        }
        models[key] = model
        if model.isOverlayKind { mayHaveOverlays = true }
        if model.kind == BirchKind.root {
            rootModel = model
            syncOverlays()
        }
    }

    func model(for node: SwiftUINode) -> BirchNodeModel? {
        models[ObjectIdentifier(node)]
    }

    public func didAttach(parent: SwiftUINode, child: SwiftUINode, index: Int32) {
        guard let p = models[ObjectIdentifier(parent)],
              let c = models[ObjectIdentifier(child)] else { return }
        p.children.insert(c, at: min(Int(index), p.children.count))
        if mayHaveOverlays && c.containsActiveOverlay { syncOverlays() }
    }

    public func didRemoveChildren(parent: SwiftUINode, index: Int32, count: Int32) {
        guard let p = models[ObjectIdentifier(parent)] else { return }
        let lo = max(0, min(Int(index), p.children.count))
        let hi = max(lo, min(Int(index) + Int(count), p.children.count))
        let removesOverlay = !activeOverlays.isEmpty && p.children[lo..<hi].contains { $0.containsActiveOverlay }
        p.children.removeSubrange(lo..<hi)
        // Compose may detach a subtree temporarily for movable content and attach the
        // same Swift model instances again during late apply. Permanent disposal arrives
        // through didDispose; only that callback purges the model registry.
        if removesOverlay { syncOverlays() }
    }

    public func didMoveChildren(parent: SwiftUINode, from: Int32, to: Int32, count: Int32) {
        guard let p = models[ObjectIdentifier(parent)] else { return }
        let from_ = max(0, min(Int(from), p.children.count))
        let hi = max(from_, min(Int(from) + Int(count), p.children.count))
        let moving = Array(p.children[from_..<hi])
        p.children.removeSubrange(from_..<hi)
        let target = max(0, min(Int(to), p.children.count))
        p.children.insert(contentsOf: moving, at: target)
        if activeOverlays.count > 1 && moving.contains(where: { $0.containsActiveOverlay }) {
            syncOverlays()
        }
    }

    public func didUpdate(node: SwiftUINode) {
        models[ObjectIdentifier(node)]?.refresh(from: node)
    }

    public func didDispose(node: SwiftUINode) {
        let key = ObjectIdentifier(node)
        if let removed = models.removeValue(forKey: key) {
            removed.cancelPendingImageDecode()
            removed.children.forEach(purge)
            if rootModel === removed {
                rootModel = nil
                syncOverlays()
            }
        }
    }

    func syncOverlays() {
        guard mayHaveOverlays || !activeOverlays.isEmpty else { return }
        var collected: [BirchNodeModel] = []
        if let root = rootModel {
            collectActiveOverlays(in: root, into: &collected)
        }
        let changed = collected.count != activeOverlays.count ||
            zip(collected, activeOverlays).contains { ObjectIdentifier($0.0) != ObjectIdentifier($0.1) }
        if changed {
            activeOverlays = collected
        }
    }

    private func collectActiveOverlays(in node: BirchNodeModel, into output: inout [BirchNodeModel]) {
        for child in node.children {
            if child.isActiveOverlay {
                output.append(child)
            }
            collectActiveOverlays(in: child, into: &output)
        }
    }

    private func purge(_ model: BirchNodeModel) {
        model.cancelPendingImageDecode()
        models.removeValue(forKey: ObjectIdentifier(model.kotlinNode))
        model.children.forEach(purge)
    }
}

// MARK: - Root Overlays

private struct BirchOverlayHeightKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = max(value, nextValue())
    }
}

private struct BirchRootOverlayLayer: View {
    @ObservedObject var bridge: BirchSwiftUIBridge

    var body: some View {
        ZStack {
            ForEach(bridge.activeOverlays) { overlay in
                BirchRootOverlayItemView(overlay: overlay)
            }
        }
    }
}

private struct BirchRootOverlayItemView: View {
    @ObservedObject var overlay: BirchNodeModel
    @State private var measuredHeight: CGFloat = 0

    var body: some View {
        let alignment = overlay.kind == BirchKind.bottomSheet
            ? SwiftUI.Alignment.bottom
            : birch2DAlignment(overlay.overlayAlignment)
        ZStack(alignment: alignment) {
            if overlay.overlayModal {
                let baseScrim = overlay.overlayScrimColor ?? Color.black.opacity(0.45)
                baseScrim
                    .opacity(overlay.overlayProgress)
                    .ignoresSafeArea()
                    .contentShape(Rectangle())
                    .onTapGesture {
                        if overlay.overlayDismissOnOutsideClick {
                            overlay.kotlinNode.performDismiss(reasonOrdinal: 1)
                        }
                    }
            }

            overlaySurface
                .opacity(overlay.overlayTransformAlpha)
                .scaleEffect(overlay.overlayTransformScale)
                .offset(
                    x: overlay.kind == BirchKind.popup ? overlay.overlayOffsetX : 0,
                    y: (overlay.kind == BirchKind.popup ? overlay.overlayOffsetY : 0) +
                        (overlay.overlayTransformSlideY * measuredHeight)
                )
        }
    }

    @ViewBuilder
    private var overlaySurface: some View {
        let baseContent = ZStack {
            ForEach(overlay.children) { child in
                BirchNodeView(model: child)
            }
        }
        .birchPadding(overlay)
        .birchSize(overlay)
        .birchPaint(overlay)
        .birchScale(overlay)
        .background(
            GeometryReader { proxy in
                Color.clear.preference(key: BirchOverlayHeightKey.self, value: proxy.size.height)
            }
        )
        .onPreferenceChange(BirchOverlayHeightKey.self) { nextHeight in
            if abs(measuredHeight - nextHeight) > 0.5 {
                measuredHeight = nextHeight
            }
        }

        if overlay.kind == BirchKind.bottomSheet {
            switch overlay.overlayDetent {
            case 1:
                baseContent.frame(
                    maxWidth: .infinity,
                    minHeight: UIScreen.main.bounds.height * 0.5,
                    alignment: .top
                )
            case 2:
                baseContent.frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
            default:
                baseContent.frame(maxWidth: .infinity, alignment: .top)
            }
        } else {
            baseContent
        }
    }
}

// MARK: - Image

public struct BirchImageView: View {
    @ObservedObject public var model: BirchNodeModel

    public init(model: BirchNodeModel) { self.model = model }

    public var body: some View {
        if let ui = model.decodedImage {
            scaledImage(ui)
                .accessibilityLabel(model.imageDescription ?? "")
                .accessibilityHidden(model.imageDescription == nil || model.imageDescription!.isEmpty)
        } else {
            Color.clear
        }
    }

    @ViewBuilder
    private func scaledImage(_ ui: UIImage) -> some View {
        // 0 Fit, 1 Crop, 2 FillBounds, 3 Inside, 4 None (birch ContentScale.ordinal ordering)
        switch model.contentScaleIndex {
        case 1:
            Image(uiImage: ui)
                .resizable()
                .aspectRatio(contentMode: .fill)
                .clipped()
        case 2:
            Image(uiImage: ui)
                .resizable()
        case 3:
            if #available(iOS 16.0, *) {
                ViewThatFits(in: .horizontal) {
                    Image(uiImage: ui)
                    Image(uiImage: ui)
                        .resizable()
                        .aspectRatio(contentMode: .fit)
                }
            } else {
                Image(uiImage: ui)
                    .resizable()
                    .aspectRatio(contentMode: .fit)
            }
        case 4:
            Image(uiImage: ui)
                .clipped()
        default:
            Image(uiImage: ui)
                .resizable()
                .aspectRatio(contentMode: .fit)
        }
    }
}
