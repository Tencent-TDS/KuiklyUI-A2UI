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
    func testBinding() {
        open("A2UIComposeBinding")
        let input = app.textFields.firstMatch
        XCTAssertTrue(input.waitForExistence(timeout: 5), app.debugDescription)
        input.tap()
        input.typeText(" Device")
        XCTAssertTrue(app.staticTexts["Kuikly Compose A2UI Device"].waitForExistence(timeout: 5), app.debugDescription)
        capture("Binding-input-and-mirror")
        for _ in 0..<5 { app.buttons["键盘模式"].tap() }
        XCTAssertTrue(app.secureTextFields.firstMatch.waitForExistence(timeout: 5), app.debugDescription)
        capture("Binding-password")
    }

    func testDateDialogs() {
        open("A2UIComposeBinding")
        for label in ["Choose date", "Choose time", "Choose date and time"] {
            let button = app.buttons[label]
            for _ in 0..<6 {
                if button.exists && button.isHittable { break }
                app.swipeUp()
            }
            XCTAssertTrue(button.exists && button.isHittable, "\(label): \(app.debugDescription)")
            button.tap()
            XCTAssertTrue(app.buttons["Cancel"].waitForExistence(timeout: 5), app.debugDescription)
            capture(label)
            app.buttons["Cancel"].tap()
            XCTAssertFalse(app.buttons["Cancel"].exists)
        }
    }
    func testDateConfirmAndOutsideDismissal() {
        open("A2UIComposeBinding")
        let button = app.buttons["Choose date"]
        for _ in 0..<6 {
            if button.exists && button.isHittable { break }
            app.swipeUp()
        }
        XCTAssertTrue(button.exists && button.isHittable)
        button.tap()
        XCTAssertTrue(app.buttons["Confirm"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.buttons["Cancel"].exists)
        XCTAssertTrue(app.buttons["Confirm"].isEnabled)
        app.buttons["Confirm"].tap()
        let closed = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: app.buttons["Confirm"])
        XCTAssertEqual(XCTWaiter.wait(for: [closed], timeout: 5), .completed)
        button.tap()
        XCTAssertTrue(app.buttons["Confirm"].waitForExistence(timeout: 5))
        app.buttons["25"].tap()
        app.buttons["Confirm"].tap()
        let changed = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: app.buttons["Confirm"])
        XCTAssertEqual(XCTWaiter.wait(for: [changed], timeout: 5), .completed)
        let dateValue = NSPredicate(format: "value == %@", "2026-12-25")
        XCTAssertTrue(app.textViews.matching(dateValue).firstMatch.exists || app.textFields.matching(dateValue).firstMatch.exists, app.debugDescription)
        button.tap()
        XCTAssertTrue(app.buttons["Cancel"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["2026-12-25"].exists, app.debugDescription)
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.01, dy: 0.5)).tap()
        XCTAssertFalse(app.buttons["Cancel"].exists)
        capture("Date-confirm-and-outside-dismiss")
    }

    func testThemeOutsideDismissalAndReopen() {
        open("A2UIComposeTheme")
        app.buttons["打开主题弹层"].tap()
        XCTAssertTrue(app.staticTexts["主题弹层内容"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.buttons["Close"].exists)
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.01, dy: 0.5)).tap()
        XCTAssertFalse(app.staticTexts["主题弹层内容"].exists)
        app.buttons["打开主题弹层"].tap()
        XCTAssertTrue(app.staticTexts["主题弹层内容"].waitForExistence(timeout: 5))
        app.buttons["Close"].tap()
        XCTAssertFalse(app.staticTexts["主题弹层内容"].exists)
    }

    func testCustom() {
        open("A2UIComposeCustom")
        for type in ["pie", "doughnut", "line", "area", "bar", "scatter", "radar"] {
            app.buttons[type].tap()
            XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "extension=\(type)")).firstMatch.waitForExistence(timeout: 5))
            capture("Chart-\(type)")
            app.buttons["单步"].tap()
            capture("Chart-\(type)-updated")
        }
        app.buttons["table"].tap()
        let header = app.staticTexts["商品"]
        let row = app.buttons["商品 0, 1"]
        XCTAssertTrue(header.waitForExistence(timeout: 5))
        XCTAssertTrue(row.waitForExistence(timeout: 5))
        XCTAssertGreaterThan(row.frame.midY, header.frame.midY)
        row.tap()
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "tableRowTap")).firstMatch.waitForExistence(timeout: 5))
        capture("Table-row-action")
    }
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
    func testTheme() {
        open("A2UIComposeTheme")
        XCTAssertTrue(app.staticTexts["主题面板一"].waitForExistence(timeout: 5))
        app.buttons["主题二"].tap()
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "主题面板二")).firstMatch.waitForExistence(timeout: 5))
        app.buttons["主题"].tap()
        capture("Theme-markdown-font-override")
        app.buttons["清主题"].tap()
        app.buttons["打开主题弹层"].tap()
        XCTAssertTrue(app.staticTexts["主题弹层内容"].waitForExistence(timeout: 5))
        capture("Theme-modal")
        app.buttons["Close"].tap()
        XCTAssertFalse(app.staticTexts["主题弹层内容"].exists)
        app.buttons["主题一"].tap()
        XCTAssertTrue(app.staticTexts["主题面板一"].exists)
    }
    func testAudioPlaybackAndRemoval() {
        open("A2UIComposeCustom")
        app.buttons["音频"].tap()
        let play = app.buttons["Play"]
        expectation(for: NSPredicate(format: "exists == true AND enabled == true"), evaluatedWith: play)
        waitForExpectations(timeout: 40)
        play.tap()
        XCTAssertTrue(app.buttons["Pause"].waitForExistence(timeout: 5))
        let progress = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "[1-9][0-9]*s / [0-9]+s")).firstMatch
        XCTAssertTrue(progress.waitForExistence(timeout: 8))
        capture("Audio-playing")
        app.buttons["Pause"].tap()
        XCTAssertTrue(play.waitForExistence(timeout: 5))
        play.tap()
        app.buttons["删除"].tap()
        XCTAssertFalse(app.buttons["Pause"].exists)
        capture("Audio-removed")
    }

    func testImageDecodeCancelReplaceAndRemove() {
        open("A2UIComposeCustom")
        app.buttons["图片"].tap()
        let decoded = app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "image-decoded=sample")).firstMatch
        XCTAssertTrue(decoded.waitForExistence(timeout: 30), app.debugDescription)
        XCTAssertTrue(app.images["验收图片"].waitForExistence(timeout: 10), app.debugDescription)
        capture("Image-decoded")
        app.buttons["慢请求"].tap()
        let pending = app.staticTexts["图片任务：1"]
        XCTAssertTrue(pending.waitForExistence(timeout: 5))
        sleep(1)
        app.buttons["图片"].tap()
        let cancelled = app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "image-cancelled=slow")).firstMatch
        XCTAssertTrue(cancelled.waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertTrue(app.staticTexts["图片任务：0"].waitForExistence(timeout: 30))
        XCTAssertTrue(app.images["验收图片"].exists)
        sleep(11)
        XCTAssertFalse(app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "image-decoded=slow")).firstMatch.exists)
        capture("Image-cancelled-replaced")
        app.buttons["慢请求"].tap()
        XCTAssertTrue(pending.waitForExistence(timeout: 5))
        app.buttons["删除"].tap()
        XCTAssertTrue(app.staticTexts["图片任务：0"].waitForExistence(timeout: 5))
        XCTAssertFalse(app.images["验收图片"].exists)
        capture("Image-removed")
    }

    func testProtocol() { mountUpdateAndReopen("Protocol") }
    func testCoexistence() { mountUpdateAndReopen("Coexistence") }
}
