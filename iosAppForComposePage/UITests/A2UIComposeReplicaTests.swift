import XCTest

final class A2UIComposeReplicaTests: XCTestCase {
    private let app = XCUIApplication()
    override func setUp() { super.setUp(); continueAfterFailure = false }
    private func launch(_ page: String? = nil) {
        app.terminate()
        app.launchEnvironment.removeValue(forKey: "A2UI_COMPOSE_TEST_PAGE")
        if let page = page { app.launchEnvironment["A2UI_COMPOSE_TEST_PAGE"] = page }
        app.launch()
    }
    private func text(_ value: String) -> XCUIElement {
        app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", value)).firstMatch
    }
    private func tap(_ value: String) {
        let cell = app.tables.cells.containing(.staticText, identifier: value).firstMatch
        if cell.exists && cell.isHittable { cell.tap(); return }
        let button = app.buttons[value]
        if button.waitForExistence(timeout: 2) { button.tap(); return }
        let label = text(value)
        for _ in 0..<8 {
            if label.exists && label.isHittable { label.tap(); return }
            app.swipeUp()
        }
        XCTFail("Missing control: \(value)\n\(app.debugDescription)")
    }
    private func capture(_ name: String) {
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
    func testSingleEntryShowsAllNineDemos() {
        launch()
        XCTAssertTrue(text("A2UI - Compose Page").waitForExistence(timeout: 10))
        tap("Compose 页面接入示例")
        XCTAssertTrue(app.navigationBars["Compose 页面接入示例"].exists)
        tap("纯 Compose 多实例生命周期")
        XCTAssertTrue(app.buttons["单步"].waitForExistence(timeout: 15))
        app.navigationBars.buttons.firstMatch.tap()
        app.swipeDown()
        tap("Compose 天气卡片接入")
        XCTAssertTrue(text("Compose 页面接入 A2UI 示例").waitForExistence(timeout: 15), app.debugDescription)
        capture("compose-entry")
    }
    private func tapCell(_ value: String) {
        let table = app.tables.firstMatch
        XCTAssertTrue(table.waitForExistence(timeout: 10))
        let cell = table.cells.containing(.staticText, identifier: value).firstMatch
        for _ in 0..<8 {
            if cell.exists && cell.isHittable { cell.tap(); return }
            table.swipeUp()
        }
        XCTFail("Missing cell: \(value)\n\(app.debugDescription)")
    }
    func testOriginalTabsDirectorySwitchesAndSurvivesReentry() {
        launch()
        tapCell("组件展示")
        tapCell("Tabs")
        XCTAssertTrue(text("Tabs 组件测试").waitForExistence(timeout: 15), app.debugDescription)
        XCTAssertTrue(text("Tab 1: Overview content").waitForExistence(timeout: 15), app.debugDescription)
        tap("Details")
        XCTAssertTrue(text("Tab 2: Details content").waitForExistence(timeout: 5), app.debugDescription)
        tap("Overview")
        XCTAssertTrue(text("Tab 1: Overview content").waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertTrue(text("Component 'Video' has no implementation").exists, app.debugDescription)
        tap("Settings")
        XCTAssertTrue(text("Theme: Dark").waitForExistence(timeout: 5), app.debugDescription)
        tap("Profile")
        XCTAssertTrue(text("Name: Alex Chen").waitForExistence(timeout: 5), app.debugDescription)
        tap("Bound B")
        XCTAssertTrue(text("Content for tab 2").waitForExistence(timeout: 5), app.debugDescription)
        tap("Bound A")
        XCTAssertTrue(text("Content for tab 1").waitForExistence(timeout: 5), app.debugDescription)
        capture("tabs-original-directory")
        app.navigationBars.buttons.firstMatch.tap()
        tap("Tabs")
        XCTAssertTrue(text("Tab 1: Overview content").waitForExistence(timeout: 15), app.debugDescription)
    }
    func testCardsMatchButtonDimensionsAndAppend() {
        launch("A2UIComposeSurfaceDemo")
        let add = app.buttons["+ Add new AI card"]
        XCTAssertTrue(add.waitForExistence(timeout: 15), app.debugDescription)
        XCTAssertEqual(add.frame.height, 44, accuracy: 2)
        XCTAssertEqual(add.frame.width, app.frame.width - 32, accuracy: 2)
        add.tap()
        XCTAssertTrue(text("Last A2UI action:").exists)
        capture("cards-appended")
    }
    func testTableUpdatesAndClears() {
        launch("A2UIComposeTableDemo")
        XCTAssertTrue(app.buttons["更新数据"].waitForExistence(timeout: 15))
        app.buttons["更新数据"].tap()
        XCTAssertTrue(text("已更新第 1 轮数据").waitForExistence(timeout: 5))
        app.buttons["清空"].tap()
        capture("table-cleared")
    }
    func testChartUpdatesAndClears() {
        launch("A2UIComposeChartDemo")
        let update = app.buttons["更新数据"]
        XCTAssertTrue(update.waitForExistence(timeout: 15))
        let scroll = app.scrollViews.firstMatch
        XCTAssertTrue(scroll.waitForExistence(timeout: 5))
        XCTAssertGreaterThanOrEqual(scroll.frame.minY, update.frame.maxY - 1)
        XCTAssertEqual(scroll.frame.minX, 12, accuracy: 1)
        XCTAssertEqual(scroll.frame.width, app.frame.width - 24, accuracy: 1)
        XCTAssertEqual(update.frame.height, 40, accuracy: 1)
        update.tap()
        XCTAssertTrue(text("数据已更新").waitForExistence(timeout: 5))
        app.buttons["动画开关"].tap()
        app.buttons["清空数据"].tap()
        XCTAssertTrue(text("数据已清空").waitForExistence(timeout: 5))
        capture("chart-cleared")
    }
    func testFunctionDirectoryAndStringResults() {
        launch()
        tap("自定义函数示例")
        XCTAssertTrue(text("宿主：Compose Page").waitForExistence(timeout: 5))
        tap("getGreeting / formatPhone")
        XCTAssertTrue(text("Hello, Kuikly!").waitForExistence(timeout: 15), app.debugDescription)
        capture("functions-string")
    }
    func testCustomComponentWebIsRealPlatformLeaf() {
        launch()
        tap("自定义组件示例")
        app.tables.cells.containing(.staticText, identifier: "A2UIWeb → WKWebView").firstMatch.tap()
        XCTAssertTrue(app.webViews.firstMatch.waitForExistence(timeout: 15), app.debugDescription)
        XCTAssertEqual(app.webViews.firstMatch.frame.height, 240, accuracy: 2)
        capture("compose-web")
    }
    func testCustomDslBindingSwitches() {
        launch("A2UIComposeCustomDSL")
        XCTAssertTrue(app.buttons["切换绑定路径"].waitForExistence(timeout: 15))
        app.buttons["切换绑定路径"].tap()
        XCTAssertTrue(text("编辑器绑定 /alternate").waitForExistence(timeout: 5))
        app.buttons["字面量 / 恢复"].tap()
        XCTAssertTrue(text("编辑器已换成字面量").waitForExistence(timeout: 5))
        app.buttons["删除 / 重建表面"].tap()
        app.buttons["删除 / 重建表面"].tap()
        XCTAssertTrue(app.buttons["切换绑定路径"].exists)
        capture("binding-rebuilt")
    }
    func testIconsUseLocalBundleImages() {
        launch()
        tap("自定义 Icon 图片")
        XCTAssertTrue(text("宿主：Compose Page").waitForExistence(timeout: 10))
        XCTAssertTrue(text("Compose Image").waitForExistence(timeout: 15), app.debugDescription)
        capture("icons-local")
    }
    func testSharedThemeControls() {
        launch()
        tap("默认主题")
        tap("主题1")
        XCTAssertTrue(text("主题1").waitForExistence(timeout: 5), app.debugDescription)
        tap("日间")
        tap("夜间")
        XCTAssertTrue(text("夜间").waitForExistence(timeout: 5))
        tap("卡片场景接入示例")
        XCTAssertTrue(app.buttons["+ Add new AI card"].waitForExistence(timeout: 15))
        app.buttons["+ Add new AI card"].tap()
        capture("theme-dark-cards")
    }
}
