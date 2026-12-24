import XCTest
import UIKit
import A2UIDemo
@testable import A2UIComposeApp

final class A2UIComposeHostingTests: XCTestCase {
    func testComposeOnlyRoutes() {
        XCTAssertEqual(ComposePageRoutes.replicas.count, 6)
        XCTAssertEqual(ComposePageRoutes.demos.count, 9)
        for (alias, page) in ComposePageRoutes.replicas {
            XCTAssertEqual(ComposePageRoutes.resolve(alias), page)
            XCTAssertEqual(ComposePageRoutes.resolve(page), page)
        }
        for page in ComposePageRoutes.demos { XCTAssertEqual(ComposePageRoutes.resolve(page.0), page.0) }
        for page in ["ComposeSampleWithA2UI", "A2UIBridgeDemo", "A2UIComposeUnknown", "Unknown", "KuiklyPage"] { XCTAssertNil(ComposePageRoutes.resolve(page)) }
    }
    func testSingleComposeEntryAndReplicaNavigation() {
        let list = A2UIDemoListViewController()
        XCTAssertEqual(list.sections.count, 2)
        XCTAssertEqual(list.sections[0].entries.count, 7)
        XCTAssertEqual(list.sections[1].entries.count, 1)
        XCTAssertEqual(list.sections.flatMap { $0.entries }.filter { $0.build() is ComposeDemoListViewController }.count, 1)
        XCTAssertEqual(list.listRowHeight, 92)
        XCTAssertFalse(list.headerSubtitle.contains("Kuikly"))
    }
    func testBundleAssetsAndImageValidation() throws {
        for directory in ["a2ui_components", "a2ui_custom_components", "a2ui_custom_functions", "a2ui_icons", "v1_0/theme_config"] {
            let url = try A2UIComposeAssets.localURL(directory)
            XCTAssertTrue(FileManager.default.fileExists(atPath: url.path), directory)
        }
        XCTAssertTrue(try A2UIComposeAssets.imageDataURI("assets://a2ui_icons/star.png").hasPrefix("data:image/"))
        for invalid in ["../Info.plist", "/Info.plist", "a2ui_icons/../Info.plist", "a2ui_icons//star.png", "a2ui_icons\\star.png"] {
            XCTAssertThrowsError(try A2UIComposeAssets.localURL(invalid))
        }
        XCTAssertThrowsError(try A2UIComposeAssets.imageDataURI("data:image/png;base64,bm90IGFuIGltYWdl"))
    }
    func testFunctionReturnSemantics() {
        XCTAssertEqual(CustomFunctionComposeDemoViewController.invoke(name: "getGreeting", argsJSON: "{\"name\":\"iOS\"}") as? String, "Hello, iOS!")
        XCTAssertEqual(CustomFunctionComposeDemoViewController.invoke(name: "formatPhone", argsJSON: "{\"phone\":\"13812345678\"}") as? String, "138-1234-5678")
        XCTAssertEqual(CustomFunctionComposeDemoViewController.invoke(name: "isVip", argsJSON: "{\"level\":3}") as? NSNumber, NSNumber(value: true))
        XCTAssertEqual(CustomFunctionComposeDemoViewController.invoke(name: "calculateDiscount", argsJSON: "{\"price\":100,\"rate\":0.8}") as? NSNumber, NSNumber(value: 80))
    }
}
