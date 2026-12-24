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

    func testPureComposeRoutesMountUpdateAndReopen() {
        for page in ["Components", "Cards", "Binding", "Custom", "List", "Theme", "Protocol", "Coexistence"] {
            open("A2UICompose\(page)")
            capture("\(page)-mounted")
            app.buttons["单步"].tap()
            app.buttons["重建"].tap()
            XCTAssertTrue(app.buttons["单步"].exists)
            capture("\(page)-recreated")
        }
    }
}
