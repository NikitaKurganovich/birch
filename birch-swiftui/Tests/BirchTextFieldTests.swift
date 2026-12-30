// Add this file and Sources/BirchSwiftUI.swift to the same iOS XCTest target and link BirchKit.
import BirchKit
import XCTest

final class BirchTextFieldTests: XCTestCase {
    func testBridgeCopiesTextFieldSnapshot() throws {
        let bridge = BirchSwiftUIBridge()
        let field = SwiftUINode(kind: Int32(BirchKind.textField))
        field.value = "A\u{1F642}B"
        field.placeholder = "Enter text"
        field.placeholderArgb = 0xFF112233
        field.cursorArgb = 0xFF445566
        field.selectionArgb = 0xFF778899
        field.singleLine = true
        field.minLines = 2
        field.maxLines = 5
        field.enabled = false
        field.readOnly = true
        field.isError = true
        field.keyboardType = 2
        field.capitalization = 3
        field.imeAction = 4
        field.autoCorrect = 0
        field.spellCheck = 1
        field.contentType = 2
        field.letterSpacing = 0.5
        field.contentDescription = "Field label"
        field.requestFocusVersion = 3
        field.clearFocusVersion = 4
        field.selectionStart = 1
        field.selectionEnd = 3

        bridge.didCreate(node: field)

        let model = try XCTUnwrap(bridge.model(for: field))
        XCTAssertEqual(model.kind, BirchKind.textField)
        XCTAssertEqual(Array(model.value.utf16), [0x0041, 0xD83D, 0xDE42, 0x0042])
        XCTAssertEqual(model.placeholder, "Enter text")
        XCTAssertEqual(model.placeholderArgb, 0xFF112233)
        XCTAssertEqual(model.cursorArgb, 0xFF445566)
        XCTAssertEqual(model.selectionArgb, 0xFF778899)
        XCTAssertTrue(model.singleLine)
        XCTAssertEqual(model.minLines, 2)
        XCTAssertEqual(model.maxLines, 5)
        XCTAssertFalse(model.enabled)
        XCTAssertTrue(model.readOnly)
        XCTAssertTrue(model.isError)
        XCTAssertEqual(model.keyboardType, 2)
        XCTAssertEqual(model.capitalization, 3)
        XCTAssertEqual(model.imeAction, 4)
        XCTAssertEqual(model.autoCorrect, 0)
        XCTAssertEqual(model.spellCheck, 1)
        XCTAssertEqual(model.contentType, 2)
        XCTAssertEqual(model.letterSpacing, 0.5)
        XCTAssertEqual(model.contentDescription, "Field label")
        XCTAssertEqual(model.requestFocusVersion, 3)
        XCTAssertEqual(model.clearFocusVersion, 4)
        XCTAssertEqual(model.selectionStart, 1)
        XCTAssertEqual(model.selectionEnd, 3)
    }

    func testUpdatePreservesIdentityAndRefreshesExactUTF16AndSecureMode() throws {
        let bridge = BirchSwiftUIBridge()
        let field = SwiftUINode(kind: Int32(BirchKind.textField))
        field.value = "\u{1F642}\u{00E9}"
        field.selectionStart = 3
        field.selectionEnd = 3
        bridge.didCreate(node: field)
        let model = try XCTUnwrap(bridge.model(for: field))
        XCTAssertFalse(model.isSecure)
        XCTAssertEqual(Array(model.value.utf16), [0xD83D, 0xDE42, 0x00E9])

        field.value = "\u{1F642}e\u{0301}"
        field.selectionStart = 4
        field.selectionEnd = 4
        field.isSecure = true
        bridge.didUpdate(node: field)

        XCTAssertTrue(bridge.model(for: field) === model)
        XCTAssertTrue(model.isSecure)
        XCTAssertEqual(Array(model.value.utf16), [0xD83D, 0xDE42, 0x0065, 0x0301])
        XCTAssertEqual(model.selectionStart, 4)
        XCTAssertEqual(model.selectionEnd, 4)

        field.isSecure = false
        bridge.didUpdate(node: field)

        XCTAssertTrue(bridge.model(for: field) === model)
        XCTAssertFalse(model.isSecure)
    }

    func testDetachedSubtreeRetainsModelsForReattachmentUntilDisposal() throws {
        let bridge = BirchSwiftUIBridge()
        let root = SwiftUINode(kind: Int32(BirchKind.root))
        let column = SwiftUINode(kind: Int32(BirchKind.column))
        let field = SwiftUINode(kind: Int32(BirchKind.textField))
        [root, column, field].forEach { bridge.didCreate(node: $0) }
        bridge.didAttach(parent: root, child: column, index: 0)
        bridge.didAttach(parent: column, child: field, index: 0)
        let rootModel = try XCTUnwrap(bridge.rootModel)
        weak var releasedField: BirchNodeModel?

        do {
            let columnModel = try XCTUnwrap(bridge.model(for: column))
            let fieldModel = try XCTUnwrap(bridge.model(for: field))
            releasedField = fieldModel

            bridge.didRemoveChildren(parent: root, index: 0, count: 1)
            XCTAssertTrue(rootModel.children.isEmpty)
            XCTAssertTrue(bridge.model(for: column) === columnModel)
            XCTAssertTrue(bridge.model(for: field) === fieldModel)

            field.value = "Updated while detached"
            bridge.didUpdate(node: field)
            bridge.didAttach(parent: root, child: column, index: 0)
            XCTAssertTrue(rootModel.children.first === columnModel)
            XCTAssertTrue(columnModel.children.first === fieldModel)
            XCTAssertEqual(fieldModel.value, "Updated while detached")

            bridge.didRemoveChildren(parent: root, index: 0, count: 1)
            bridge.didDispose(node: column)
        }

        XCTAssertNil(bridge.model(for: column))
        XCTAssertNil(bridge.model(for: field))
        XCTAssertNil(releasedField)

        bridge.didDispose(node: column)
        bridge.didDispose(node: field)
        XCTAssertTrue(bridge.rootModel === rootModel)
    }

    func testRootDisposalRecursivelyReleasesAttachedModels() {
        let bridge = BirchSwiftUIBridge()
        let root = SwiftUINode(kind: Int32(BirchKind.root))
        let column = SwiftUINode(kind: Int32(BirchKind.column))
        let field = SwiftUINode(kind: Int32(BirchKind.textField))
        [root, column, field].forEach { bridge.didCreate(node: $0) }
        bridge.didAttach(parent: root, child: column, index: 0)
        bridge.didAttach(parent: column, child: field, index: 0)
        weak var releasedRoot = bridge.rootModel
        weak var releasedField = bridge.model(for: field)
        XCTAssertNotNil(releasedRoot)
        XCTAssertNotNil(releasedField)

        bridge.didDispose(node: root)
        XCTAssertNil(bridge.rootModel)
        XCTAssertNil(bridge.model(for: root))
        XCTAssertNil(bridge.model(for: column))
        XCTAssertNil(bridge.model(for: field))
        XCTAssertNil(releasedRoot)
        XCTAssertNil(releasedField)

        bridge.didDispose(node: root)
        XCTAssertNil(bridge.rootModel)
    }
}
