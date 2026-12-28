import XCTest
import OpenKuiklyA2UIIOSRender
import OpenKuiklyIOSRender

final class A2UICatalogHostingTests: XCTestCase, KuiklyRenderViewControllerBaseDelegatorDelegate {
    private let catalogID = "demo_custom_catalog_v1_0.json"
    private var container: UIView?
    private var delegator: KuiklyRenderViewControllerBaseDelegator?
    private var creationCount = 0
    private var pageLoaded = false

    override func setUp() {
        super.setUp()
        A2UIIOSRuntime.install()
        creationCount = 0
        pageLoaded = false
    }

    override func tearDown() {
        closePage()
        A2UISurfaceView.unregisterCatalogRenderView(catalogId: catalogID, componentType: "MyA2UIView")
        super.tearDown()
    }

    private func closePage() {
        delegator?.viewWillDisappear()
        delegator?.viewDidDisappear()
        delegator = nil
        container = nil
    }

    private func registerBusinessView() throws {
        let businessClass = try XCTUnwrap(NSClassFromString("MyA2UIView") as? UIView.Type)
        A2UISurfaceView.registerCatalogRenderView(catalogId: catalogID, componentType: "MyA2UIView", creator: { [weak self] in
            self?.creationCount += 1
            return businessClass.init(frame: .zero)
        })
    }

    private func fixtureMessages() throws -> [[String: Any]] {
        let url = try XCTUnwrap(Bundle.main.url(forResource: "1_my_view", withExtension: "json", subdirectory: "a2ui_custom_components/02_my_view"))
        let fixture = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        return try XCTUnwrap(fixture["messages"] as? [[String: Any]])
    }

    private func mount(messages: [[String: Any]]) throws {
        pageLoaded = false
        let cases: [[String: Any]] = [["name": "catalog regression", "description": "", "messages": messages]]
        let data = try JSONSerialization.data(withJSONObject: cases)
        let view = UIView(frame: CGRect(x: 0, y: 0, width: 390, height: 844))
        container = view
        let host = KuiklyRenderViewControllerBaseDelegator(pageName: "A2UICaseList", pageData: [
            "title": "catalog regression", "cases": try XCTUnwrap(String(data: data, encoding: .utf8))
        ])
        host.delegate = self
        delegator = host
        host.viewDidLoad(with: view)
        host.viewDidLayoutSubviews()
        host.viewWillAppear()
        host.viewDidAppear()
    }

    private func descendants(of view: UIView) -> [UIView] {
        view.subviews.flatMap { [$0] + descendants(of: $0) }
    }

    private func hasText(_ text: String) -> Bool {
        guard let container else { return false }
        return descendants(of: container).compactMap { $0 as? UILabel }.contains {
            ($0.text ?? "").contains(text) || ($0.attributedText?.string ?? "").contains(text)
        }
    }

    private func waitUntil(_ condition: @escaping () -> Bool) {
        let predicate = NSPredicate { _, _ in condition() }
        let expectation = XCTNSPredicateExpectation(predicate: predicate, object: self)
        wait(for: [expectation], timeout: 15)
    }

    func testCatalogBridgeIsExportedWithRequiredSelectors() throws {
        let names = ["A2UIDemoA2UICatalogRegistryBridge", "A2UICatalogRegistryBridge", "A2UIDA2UICatalogRegistryBridge", "AUIDA2UICatalogRegistryBridge"]
        let bridgeClass: AnyClass = try XCTUnwrap(names.compactMap { NSClassFromString($0) }.first)
        XCTAssertTrue(bridgeClass.instancesRespond(to: NSSelectorFromString("registerCatalogViewJson:")))
        XCTAssertTrue(bridgeClass.instancesRespond(to: NSSelectorFromString("unregisterCatalogViewJson:")))
    }

    func testRegisteredFixtureRendersBusinessViewAndReopens() throws {
        try registerBusinessView()
        let messages = try fixtureMessages()
        for pass in 0..<2 {
            try mount(messages: messages)
            waitUntil { self.pageLoaded && self.creationCount > pass && self.hasText("Hello from MyA2UIView!") }
            XCTAssertFalse(hasText("A2UI error:"))
            let businessClass: AnyClass = try XCTUnwrap(NSClassFromString("MyA2UIView"))
            let root = try XCTUnwrap(container)
            XCTAssertTrue(descendants(of: root).contains { $0.isKind(of: businessClass) })
            closePage()
        }
    }

    func testRepeatedInstallationPreservesCatalogRegistration() throws {
        try registerBusinessView()
        A2UIIOSRuntime.install()
        A2UIIOSRuntime.install()
        try mount(messages: fixtureMessages())
        waitUntil { self.pageLoaded && self.creationCount > 0 && self.hasText("Hello from MyA2UIView!") }
        XCTAssertFalse(hasText("A2UI error:"))
    }

    func testCatalogRegistrationChangesApplyToSubsequentContexts() throws {
        let messages = try fixtureMessages()
        try registerBusinessView()
        try mount(messages: messages)
        waitUntil { self.pageLoaded && self.creationCount > 0 && self.hasText("Hello from MyA2UIView!") }
        closePage()

        A2UISurfaceView.unregisterCatalogRenderView(catalogId: catalogID, componentType: "MyA2UIView")
        let registeredCreationCount = creationCount
        A2UIIOSRuntime.install()
        try mount(messages: messages)
        waitUntil { self.pageLoaded && self.hasText("Component 'MyA2UIView' has no implementation in 'demo_custom_catalog_v1_0.json'") }
        XCTAssertEqual(creationCount, registeredCreationCount)
        closePage()

        try registerBusinessView()
        try mount(messages: messages)
        waitUntil { self.pageLoaded && self.creationCount > registeredCreationCount && self.hasText("Hello from MyA2UIView!") }
        XCTAssertFalse(hasText("A2UI error:"))
    }

    func testNativeCoreInitializationDoesNotRequireBusinessPagePreheat() throws {
        try registerBusinessView()
        let nativeSurface = A2UISurfaceView(frame: CGRect(x: 0, y: 0, width: 390, height: 844))
        defer {
            nativeSurface.destroy()
            closePage()
        }
        nativeSurface.initSurface(configJson: "{\"protocolVersion\":\"1.0\",\"strictV10\":true}", frameworkName: "A2UIDemo")
        let coreReady = expectation(description: "Native core initialization completed on Context queue")
        A2UIRenderHelper.perform(onContextQueue: {
            DispatchQueue.main.async {
                coreReady.fulfill()
            }
        })
        wait(for: [coreReady], timeout: 15)

        try mount(messages: fixtureMessages())
        waitUntil { self.pageLoaded && self.creationCount > 0 && self.hasText("Hello from MyA2UIView!") }
        XCTAssertFalse(hasText("A2UI error:"))
    }

    func testBusinessPageOpensAfterNativeSurfaceInitializesKotlin() throws {
        try registerBusinessView()
        let messages = try fixtureMessages()
        let nativeSurface = A2UISurfaceView(frame: CGRect(x: 0, y: 0, width: 390, height: 844))
        defer { nativeSurface.destroy() }
        nativeSurface.initSurface(configJson: "{\"protocolVersion\":\"1.0\",\"strictV10\":true}", frameworkName: "A2UIDemo")
        for message in messages {
            let data = try JSONSerialization.data(withJSONObject: message)
            nativeSurface.writeStream(try XCTUnwrap(String(data: data, encoding: .utf8)))
        }
        nativeSurface.finishStream()
        waitUntil {
            self.creationCount > 0 && self.descendants(of: nativeSurface).compactMap { $0 as? UILabel }.contains {
                ($0.text ?? "").contains("Hello from MyA2UIView!")
            }
        }

        let nativeCreationCount = creationCount
        try mount(messages: messages)
        waitUntil { self.pageLoaded && self.creationCount > nativeCreationCount && self.hasText("Hello from MyA2UIView!") }
        XCTAssertFalse(hasText("A2UI error:"))
    }

    func testUnregisteredCatalogReportsVisibleErrorWithoutCreatingBusinessView() throws {
        try registerBusinessView()
        A2UISurfaceView.unregisterCatalogRenderView(catalogId: catalogID, componentType: "MyA2UIView")
        try mount(messages: fixtureMessages())
        waitUntil { self.pageLoaded && self.hasText("Component 'MyA2UIView' has no implementation in 'demo_custom_catalog_v1_0.json'") }
        XCTAssertTrue(hasText("A2UI error: case #1"))
        XCTAssertEqual(creationCount, 0)
        closePage()
        try registerBusinessView()
        try mount(messages: fixtureMessages())
        waitUntil { self.pageLoaded && self.creationCount > 0 && self.hasText("Hello from MyA2UIView!") }
        XCTAssertFalse(hasText("A2UI error:"))
    }

    func testUnknownSurfaceCatalogReportsVisibleErrorWithoutCrashing() throws {
        try mount(messages: [["version": "1.0", "createSurface": ["surfaceId": "unknown", "catalogId": "missing_catalog_regression"]]])
        waitUntil { self.pageLoaded && self.hasText("Unknown catalog 'missing_catalog_regression'") }
        XCTAssertTrue(hasText("A2UI error: case #1"))
        XCTAssertEqual(creationCount, 0)
    }

    func fetchContextCode(withPageName pageName: String, resultCallback callback: @escaping KuiklyContextCodeCallback) {
        callback("A2UIDemo", nil)
    }

    func onPageLoadComplete(_ isSucceed: Bool, error: Error?, mode: KuiklyContextMode) {
        XCTAssertTrue(isSucceed)
        XCTAssertNil(error)
        pageLoaded = isSucceed
    }
}
