import XCTest

final class A2UIComposeDeviceTests: XCTestCase {
    private let app = XCUIApplication()

    override func setUp() {
        super.setUp()
        continueAfterFailure = false
    }

    private func open(_ page: String) {
        app.terminate()
        app.launchEnvironment["A2UI_COMPOSE_TEST_PAGE"] = page
        app.launch()
        XCTAssertTrue(app.buttons["单步"].waitForExistence(timeout: 20), app.debugDescription)
    }

    private func capture(_ name: String) {
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    private func mountUpdateAndReopen(_ page: String) {
        open("A2UICompose\(page)")
        capture("\(page)-mounted")
        app.buttons["单步"].tap()
        app.buttons["重建"].tap()
        XCTAssertTrue(app.buttons["单步"].exists)
        capture("\(page)-recreated")
    }

    func testComponents() { mountUpdateAndReopen("Components") }
    func testCards() { mountUpdateAndReopen("Cards") }
    func testBinding() { mountUpdateAndReopen("Binding") }
    func testCustom() { mountUpdateAndReopen("Custom") }
    func testList() {
        open("A2UIComposeList")
        let initial = app.staticTexts["模板行 0"]
        XCTAssertTrue(initial.waitForExistence(timeout: 5))
        app.buttons["追加"].tap()
        app.buttons["重排"].tap()
        let appended = app.staticTexts["追加行 8"]
        XCTAssertTrue(appended.waitForExistence(timeout: 5))
        let shortHeight = appended.frame.height
        app.buttons["长文"].tap()
        let longText = app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "动态高度第 1 行")).firstMatch
        XCTAssertTrue(longText.waitForExistence(timeout: 5))
        XCTAssertGreaterThan(longText.frame.height, shortHeight * 2)
        capture("List-dynamic-height")
        app.buttons["替换"].tap()
        XCTAssertTrue(app.staticTexts["替换行 0"].waitForExistence(timeout: 5))
        app.buttons["横向"].tap()
        let first = app.staticTexts["替换行 0"]
        XCTAssertTrue(first.waitForExistence(timeout: 5))
        let start = first.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5))
        start.press(forDuration: 0.05, thenDragTo: first.coordinate(withNormalizedOffset: CGVector(dx: -1.5, dy: 0.5)))
        capture("List-horizontal-scroll")
        app.buttons["纵向"].tap()
        app.buttons["重建"].tap()
        XCTAssertTrue(app.staticTexts["模板行 0"].waitForExistence(timeout: 5))
        capture("List-recreated")
    }
    func testTheme() { mountUpdateAndReopen("Theme") }
    func testProtocol() { mountUpdateAndReopen("Protocol") }
    func testCoexistence() { mountUpdateAndReopen("Coexistence") }
}
