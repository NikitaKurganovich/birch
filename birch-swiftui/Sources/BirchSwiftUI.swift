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

import Combine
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

/// Observable bridge view-model for one Birch node. Properties read straight
/// from the Kotlin [SwiftUINode] snapshot so updates fire a single
/// `objectWillChange` notification instead of mirroring 60 `@Published` fields.
public final class BirchNodeModel: ObservableObject, Identifiable {
    public let objectWillChange = ObservableObjectPublisher()
    public let id = UUID()
    public let kind: Int
    /// Identity bookkeeping back-reference (the Kotlin peer node).
    let kotlinNode: SwiftUINode

    public var text: String { kotlinNode.text }
    public var fontSize: CGFloat { CGFloat(kotlinNode.fontSize) }
    public var fontWeightIndex: Int { Int(kotlinNode.fontWeight) }
    public var textAlignIndex: Int { Int(kotlinNode.textAlign) }
    public var fontKind: Int { Int(kotlinNode.fontKind) }
    public var fontFamilyName: String { kotlinNode.fontFamilyName }
    public var fontDataBase64: String { kotlinNode.fontDataBase64 }
    public var fontFilePath: String { kotlinNode.fontFilePath }
    public var fontHandle: UIFont? { kotlinNode.fontHandle }
    public var backgroundArgb: Int64 { kotlinNode.backgroundArgb }
    public var foregroundArgb: Int64 { kotlinNode.foregroundArgb }
    public var borderColorArgb: Int64 { kotlinNode.borderColorArgb }
    public var cornerRadius: CGFloat { CGFloat(kotlinNode.cornerRadius) }
    public var borderWidth: CGFloat { CGFloat(kotlinNode.borderWidth) }
    public var opacity: Double { kotlinNode.opacity }
    public var gap: CGFloat { CGFloat(kotlinNode.gap) }
    public var arrangement: Int { Int(kotlinNode.arrangement) }
    public var crossAlignment: Int { Int(kotlinNode.crossAlignment) }
    public var boxAnchor: Int { Int(kotlinNode.boxAnchor) }
    public var grow: Double { kotlinNode.grow }
    public var enabled: Bool { kotlinNode.enabled }
    public var checked: Bool { kotlinNode.checked }
    public var selected: Bool { kotlinNode.selected }
    public var padding: CGFloat { CGFloat(kotlinNode.padding) }
    public var paddingStart: CGFloat { CGFloat(kotlinNode.paddingStart) }
    public var paddingTop: CGFloat { CGFloat(kotlinNode.paddingTop) }
    public var paddingEnd: CGFloat { CGFloat(kotlinNode.paddingEnd) }
    public var paddingBottom: CGFloat { CGFloat(kotlinNode.paddingBottom) }
    public var absolutePaddingLeft: CGFloat { CGFloat(kotlinNode.absolutePaddingLeft) }
    public var absolutePaddingTop: CGFloat { CGFloat(kotlinNode.absolutePaddingTop) }
    public var absolutePaddingRight: CGFloat { CGFloat(kotlinNode.absolutePaddingRight) }
    public var absolutePaddingBottom: CGFloat { CGFloat(kotlinNode.absolutePaddingBottom) }
    public var scaleX: CGFloat { CGFloat(kotlinNode.scaleX) }
    public var scaleY: CGFloat { CGFloat(kotlinNode.scaleY) }
    public var width: CGFloat { CGFloat(kotlinNode.width) }
    public var height: CGFloat { CGFloat(kotlinNode.height) }
    public var orientation: Int { Int(kotlinNode.orientation) }
    public var lazyItemCount: Int { Int(kotlinNode.lazyItemCount) }
    public var lazyVersion: Int { Int(kotlinNode.lazyVersion) }
    public var scrollToTargetIndex: Int { Int(kotlinNode.scrollToTargetIndex) }
    public var scrollToVersion: Int { Int(kotlinNode.scrollToVersion) }
    public var imagePath: String { kotlinNode.imagePath }
    public var imageDataBase64: String { kotlinNode.imageDataBase64 }
    public var imageURL: String { kotlinNode.imageURL }
    public var contentScaleIndex: Int { Int(kotlinNode.contentScaleIndex) }
    public var imageDescription: String? { kotlinNode.imageDescription }
    public var overlayPresented: Bool { kotlinNode.overlayPresented }
    public var overlayProgress: Double { kotlinNode.overlayProgress }
    public var overlayModal: Bool { kotlinNode.overlayModal }
    public var overlayDismissOnOutsideClick: Bool { kotlinNode.overlayDismissOnOutsideClick }
    public var overlayScrimArgb: Int64 { kotlinNode.overlayScrimArgb }
    public var overlayAlignment: Int { Int(kotlinNode.overlayAlignment) }
    public var overlayDetent: Int { Int(kotlinNode.overlayDetent) }
    public var overlayOffsetX: CGFloat { CGFloat(kotlinNode.overlayOffsetX) }
    public var overlayOffsetY: CGFloat { CGFloat(kotlinNode.overlayOffsetY) }
    public var overlayTransformAlpha: Double { kotlinNode.overlayTransformAlpha }
    public var overlayTransformScale: CGFloat { CGFloat(kotlinNode.overlayTransformScale) }
    public var overlayTransformSlideY: CGFloat { CGFloat(kotlinNode.overlayTransformSlideY) }
    public var hostView: UIView? { kotlinNode.hostView }
    public var hostController: UIViewController? { kotlinNode.hostController }
    public var slotName: String? { kotlinNode.slotName }

    public var decodedImage: UIImage?
    /// Last-synced platform image handle / async source keys.
    var handleImage: UIImage?
    private var lastImageDataBase64 = ""
    private var lastImagePath = ""
    private var overlayChildCount = 0
    private var lastOverlayActive = false
    public var children: [BirchNodeModel] = [] {
        didSet {
            overlayChildCount = children.reduce(0) { $0 + ($1.isOverlayKind ? 1 : 0) }
        }
    }

    var visibleChildren: [BirchNodeModel] {
        overlayChildCount == 0 ? children : children.filter { !$0.isOverlayKind }
    }

    var hasAbsolutePadding: Bool {
        absolutePaddingTop != 0 || absolutePaddingBottom != 0 ||
            absolutePaddingLeft != 0 || absolutePaddingRight != 0
    }

    var hasAnyPadding: Bool {
        hasAbsolutePadding || paddingTop != 0 || paddingBottom != 0 ||
            paddingStart != 0 || paddingEnd != 0
    }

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

    var overlayScrimColor: Color? { color(overlayScrimArgb) }

    init(kind: Int, kotlinNode: SwiftUINode) {
        self.kind = kind
        self.kotlinNode = kotlinNode
    }

    func cancelPendingImageDecode() {
        imageDecodeWorkItem?.cancel()
        imageDecodeWorkItem = nil
    }

    /// Refreshes derived font/image caches for this node's kind and fires a
    /// single `objectWillChange` when notifying live SwiftUI observers.
    func refresh(from node: SwiftUINode, notify: Bool = true) {
        if kind == BirchKind.text {
            syncFontIfNeeded(from: node)
        } else if kind == BirchKind.image {
            syncImageIfNeeded(from: node)
        }
        if notify {
            objectWillChange.send()
        }
        if isOverlayKind {
            let nowActive = isActiveOverlay
            if nowActive != lastOverlayActive {
                lastOverlayActive = nowActive
                bridge?.syncOverlays()
            }
        }
    }

    private func syncFontIfNeeded(from node: SwiftUINode) {
        let nextSize = CGFloat(node.fontSize)
        let nextWeight = Int(node.fontWeight)
        let nextKind = Int(node.fontKind)
        let nextFamily = node.fontFamilyName
        let nextHandle = node.fontHandle
        let nextFilePath = nextKind == 5 ? node.fontFilePath : ""
        let nextDataB64 = nextKind == 4 ? node.fontDataBase64 : ""
        let unchanged = lastFontSize == nextSize &&
            lastFontWeight == nextWeight &&
            lastFontKind == nextKind &&
            lastFontFamily == nextFamily &&
            lastFontHandle === nextHandle &&
            lastFontFilePath == nextFilePath &&
            lastFontDataBase64 == nextDataB64
        if unchanged { return }
        lastFontSize = nextSize
        lastFontWeight = nextWeight
        lastFontKind = nextKind
        lastFontFamily = nextFamily
        lastFontHandle = nextHandle
        lastFontFilePath = nextFilePath
        lastFontDataBase64 = nextDataB64
        updateResolvedFont(
            size: nextSize,
            weightIndex: nextWeight,
            kind: nextKind,
            familyName: nextFamily,
            handle: nextHandle,
            filePath: nextFilePath,
            dataBase64: nextDataB64
        )
    }

    private func syncImageIfNeeded(from node: SwiftUINode) {
        let nextHandle = node.imageHandle
        let handleChanged = handleImage !== nextHandle
        let nextB64 = nextHandle == nil ? node.imageDataBase64 : ""
        let nextPath = nextHandle == nil ? node.imagePath : ""
        let sourceChanged = handleChanged || lastImageDataBase64 != nextB64 || lastImagePath != nextPath
        if !sourceChanged { return }
        handleImage = nextHandle
        lastImageDataBase64 = nextB64
        lastImagePath = nextPath
        cancelPendingImageDecode()
        if let directImage = nextHandle {
            decodedImage = directImage
            return
        }
        if nextB64.isEmpty && nextPath.isEmpty {
            decodedImage = nil
            return
        }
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
                guard self.handleImage == nil && self.lastImageDataBase64 == nextB64 && self.lastImagePath == nextPath else { return }
                self.objectWillChange.send()
                self.decodedImage = decoded
            }
        }
        imageDecodeWorkItem = workItem
        DispatchQueue.global(qos: .userInitiated).async(execute: workItem)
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
    private var lastFontSize: CGFloat = -1
    private var lastFontWeight: Int = -1
    private var lastFontKind: Int = -1
    private var lastFontFamily = ""
    private var lastFontHandle: UIFont?
    private var lastFontFilePath = ""
    private var lastFontDataBase64 = ""

    private static let customFontCacheLimit = 64
    private static var customFontCache: [String: Font] = [:]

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

    private func updateResolvedFont(
        size: CGFloat,
        weightIndex: Int,
        kind: Int,
        familyName: String,
        handle: UIFont?,
        filePath: String,
        dataBase64: String
    ) {
        let weights: [Font.Weight] = [.thin, .ultraLight, .light, .regular, .medium, .semibold, .bold, .heavy, .black]
        let w = weights.indices.contains(weightIndex) ? weights[weightIndex] : .regular
        switch kind {
        case 1:
            resolvedFont = .system(size: size, weight: w, design: .serif)
        case 2:
            resolvedFont = .system(size: size, weight: w, design: .monospaced)
        case 3:
            resolvedFont = familyName.isEmpty ? .system(size: size, weight: w) : .custom(familyName, size: size)
        case 4, 5:
            let source = kind == 4 ? dataBase64 : filePath
            let contentDigest = "kind\(kind)|\(source.count)|\(Self.fnv1a(source.utf8))"
            let cacheKey = "\(contentDigest)|\(size)"
            Self.registeredGraphicsFontLock.lock()
            let cached = Self.customFontCache[cacheKey]
            Self.registeredGraphicsFontLock.unlock()
            if let cached {
                resolvedFont = cached
            } else {
                let loaded = Self.customFontFromData(
                    kind: kind,
                    size: size,
                    filePath: filePath,
                    dataBase64: dataBase64,
                    registrationKey: contentDigest
                ) ?? .system(size: size, weight: w)
                Self.registeredGraphicsFontLock.lock()
                if Self.customFontCache.count >= Self.customFontCacheLimit {
                    Self.customFontCache.removeAll(keepingCapacity: true)
                }
                Self.customFontCache[cacheKey] = loaded
                Self.registeredGraphicsFontLock.unlock()
                resolvedFont = loaded
            }
        case 6:
            if let handle {
                resolvedFont = Font(handle.withSize(size) as CTFont)
            } else {
                resolvedFont = .system(size: size, weight: w)
            }
        default:
            resolvedFont = .system(size: size, weight: w)
        }
    }

    private static func customFontFromData(
        kind: Int,
        size: CGFloat,
        filePath: String,
        dataBase64: String,
        registrationKey: String
    ) -> Font? {
        let data: Data?
        if kind == 4 {
            data = Data(base64Encoded: dataBase64)
        } else {
            data = try? Data(contentsOf: URL(fileURLWithPath: filePath))
        }
        guard let data, !data.isEmpty,
              let provider = CGDataProvider(data: data as CFData),
              let cgFont = CGFont(provider) else { return nil }
        registerGraphicsFont(cgFont, key: registrationKey)
        let ctFont = CTFontCreateWithGraphicsFont(cgFont, size, nil, nil)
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

/// Observes `child` so `child.grow` updates arriving after insertion trigger
/// re-layout without forcing every sibling to observe the parent stack model.
private struct BirchStackChildView: View {
    @ObservedObject var child: BirchNodeModel
    let fillCross: Bool
    let vertical: Bool

    var body: some View {
        BirchNodeView(model: child)
            .birchChildSizing(child: child, fillCross: fillCross, vertical: vertical)
    }
}

/// VStack/HStack with Birch arrangement packing. Children keep stable
/// identities (model UUIDs) without `AnyView` type erasure.
public struct BirchStackView: View {
    @ObservedObject var model: BirchNodeModel
    let vertical: Bool
    let fillsParent: Bool

    private var stackSpacing: CGFloat {
        model.arrangement == BirchArrangement.spacedBy ? model.gap : 0
    }

    public var body: some View {
        Group {
            if vertical {
                VStack(alignment: crossH, spacing: stackSpacing) { stackContent }
                    .frame(maxWidth: fillsParent ? .infinity : nil, maxHeight: fillsParent ? .infinity : nil)
            } else {
                HStack(alignment: crossV, spacing: stackSpacing) { stackContent }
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

    @ViewBuilder
    private var stackContent: some View {
        let visibleChildren = model.visibleChildren
        let fillCross = model.crossAlignment == BirchCrossAlignment.fill
        let arr = model.arrangement
        let needsInterItemSpacers = arr == BirchArrangement.spaceBetween ||
            arr == BirchArrangement.spaceAround ||
            arr == BirchArrangement.spaceEvenly
        if arr == BirchArrangement.end || arr == BirchArrangement.center ||
            arr == BirchArrangement.spaceAround || arr == BirchArrangement.spaceEvenly {
            Spacer(minLength: 0)
        }
        if needsInterItemSpacers {
            ForEach(Array(visibleChildren.enumerated()), id: \.element.id) { index, child in
                if index > 0 {
                    Spacer(minLength: 0)
                }
                BirchStackChildView(child: child, fillCross: fillCross, vertical: vertical)
            }
        } else {
            ForEach(visibleChildren) { child in
                BirchStackChildView(child: child, fillCross: fillCross, vertical: vertical)
            }
        }
        if arr == BirchArrangement.center ||
            arr == BirchArrangement.spaceAround ||
            arr == BirchArrangement.spaceEvenly {
            Spacer(minLength: 0)
        }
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
            ForEach(model.visibleChildren) { child in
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
        return ForEach(0..<count, id: \.self) { index in
            BirchLazySlotHostView(listModel: model, index: index)
                .id(index)
        }
    }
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
                .id(sm.id)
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
    func birchChildSizing(child: BirchNodeModel, fillCross: Bool, vertical: Bool) -> some View {
        if child.grow > 0 {
            if vertical {
                self.frame(maxWidth: fillCross ? .infinity : nil, maxHeight: .infinity)
                    .layoutPriority(1)
            } else {
                self.frame(maxWidth: .infinity, maxHeight: fillCross ? .infinity : nil)
                    .layoutPriority(1)
            }
        } else if fillCross {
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
        if !model.hasAnyPadding {
            self
        } else if !model.hasAbsolutePadding {
            self.padding(EdgeInsets(
                top: birchClampEdge(model.paddingTop),
                leading: birchClampEdge(model.paddingStart),
                bottom: birchClampEdge(model.paddingBottom),
                trailing: birchClampEdge(model.paddingEnd)
            ))
        } else {
            self.modifier(BirchPaddingModifier(model: model))
        }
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
        if model.backgroundArgb < 0 && model.borderWidth <= 0 && model.opacity >= 1.0 {
            self
        } else {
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

    @ViewBuilder
    func birchScale(_ model: BirchNodeModel) -> some View {
        if model.scaleX != 1 || model.scaleY != 1 {
            self.scaleEffect(x: model.scaleX, y: model.scaleY, anchor: .center)
        } else {
            self
        }
    }
}

private func birchClampEdge(_ value: CGFloat) -> CGFloat {
    min(value, CGFloat(Float.greatestFiniteMagnitude))
}

private struct BirchPaddingModifier: ViewModifier {
    @Environment(\.layoutDirection) private var layoutDirection
    let model: BirchNodeModel

    func body(content: Content) -> some View {
        let rtl = layoutDirection == .rightToLeft
        return content.padding(EdgeInsets(
            top: birchClampEdge(model.paddingTop + model.absolutePaddingTop),
            leading: birchClampEdge(model.paddingStart + (rtl ? model.absolutePaddingRight : model.absolutePaddingLeft)),
            bottom: birchClampEdge(model.paddingBottom + model.absolutePaddingBottom),
            trailing: birchClampEdge(model.paddingEnd + (rtl ? model.absolutePaddingLeft : model.absolutePaddingRight))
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
    private var overlayModelKeys: Set<ObjectIdentifier> = []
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
        overlayModelKeys.removeAll()
        rootModel = nil
        hostController = nil
        slots.removeAll()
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
            existing.refresh(from: node, notify: true)
            if existing.kind == BirchKind.root && rootModel !== existing {
                rootModel = existing
            }
            if existing.isOverlayKind {
                overlayModelKeys.insert(key)
                syncOverlays()
            }
            return
        }
        let model = BirchNodeModel(kind: Int(node.kind), kotlinNode: node)
        model.bridge = self
        model.refresh(from: node, notify: false)
        if model.kind == BirchKind.button || model.kind == BirchKind.radioButton {
            let node = node
            model.onTap = { node.performClick() }
        } else if model.kind == BirchKind.switchControl || model.kind == BirchKind.checkbox {
            let node = node
            model.onCheckedChange = { next in node.performCheckedChange(value: next) }
        }
        models[key] = model
        if model.kind == BirchKind.root { rootModel = model }
        if model.isOverlayKind {
            overlayModelKeys.insert(key)
            syncOverlays()
        }
    }

    func model(for node: SwiftUINode) -> BirchNodeModel? {
        models[ObjectIdentifier(node)]
    }

    private var hasAnyActiveOverlay: Bool {
        overlayModelKeys.contains { models[$0]?.isActiveOverlay == true }
    }

    public func didAttach(parent: SwiftUINode, child: SwiftUINode, index: Int32) {
        guard let p = models[ObjectIdentifier(parent)],
              let c = models[ObjectIdentifier(child)] else { return }
        p.objectWillChange.send()
        p.children.insert(c, at: min(Int(index), p.children.count))
        if hasAnyActiveOverlay || !activeOverlays.isEmpty { syncOverlays() }
    }

    public func didRemoveChildren(parent: SwiftUINode, index: Int32, count: Int32) {
        guard let p = models[ObjectIdentifier(parent)] else { return }
        let lo = max(0, min(Int(index), p.children.count))
        let hi = max(lo, min(Int(index) + Int(count), p.children.count))
        p.objectWillChange.send()
        p.children.removeSubrange(lo..<hi)
        // Compose may detach a subtree temporarily for movable content and attach the
        // same Swift model instances again during late apply. Permanent disposal arrives
        // through didDispose; only that callback purges the model registry.
        if hasAnyActiveOverlay || !activeOverlays.isEmpty { syncOverlays() }
    }

    public func didMoveChildren(parent: SwiftUINode, from: Int32, to: Int32, count: Int32) {
        guard let p = models[ObjectIdentifier(parent)] else { return }
        let from_ = max(0, min(Int(from), p.children.count))
        let hi = max(from_, min(Int(from) + Int(count), p.children.count))
        let moving = Array(p.children[from_..<hi])
        p.objectWillChange.send()
        p.children.removeSubrange(from_..<hi)
        let target = max(0, min(Int(to), p.children.count))
        for (offset, m) in moving.enumerated() {
            p.children.insert(m, at: min(target + offset, p.children.count))
        }
        if hasAnyActiveOverlay || !activeOverlays.isEmpty { syncOverlays() }
    }

    public func didUpdate(node: SwiftUINode) {
        models[ObjectIdentifier(node)]?.refresh(from: node, notify: true)
    }

    public func didDispose(node: SwiftUINode) {
        let key = ObjectIdentifier(node)
        let hadActiveOverlays = !activeOverlays.isEmpty || hasAnyActiveOverlay
        if let removed = models.removeValue(forKey: key) {
            overlayModelKeys.remove(key)
            removed.cancelPendingImageDecode()
            removed.children.forEach(purge)
            if rootModel === removed {
                rootModel = nil
            }
        }
        if hadActiveOverlays { syncOverlays() }
    }

    func syncOverlays() {
        if !hasAnyActiveOverlay {
            if !activeOverlays.isEmpty { activeOverlays = [] }
            return
        }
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
        let key = ObjectIdentifier(model.kotlinNode)
        model.cancelPendingImageDecode()
        models.removeValue(forKey: key)
        overlayModelKeys.remove(key)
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
