import Foundation
import UIKit
#if canImport(KuiklyIOSRender)
import KuiklyIOSRender
#else
import OpenKuiklyIOSRender
#endif

/// Install once after configuring Kuikly. Existing containers and delegates are unchanged.
@objc(A2UIIOSRuntime)
public final class A2UIIOSRuntime: NSObject {
    private static let installationLock = NSLock()
    private static var installed = false
    private static let extensionProvider = A2UIIOSRenderExtension()
    private static let contextsLock = NSLock()
    private static var readyFrameworks = Set<String>()
    private static var applied: [String: A2UIRegistrationSnapshot] = [:]

    @objc public static var isInstalled: Bool {
        installationLock.lock()
        defer { installationLock.unlock() }
        return installed
    }

    /// Registers native factories only; does not initialize a Kotlin entry or preheat pages.
    @objc public static func install() {
        installationLock.lock()
        defer { installationLock.unlock() }
        guard !installed else { return }
        KuiklyRenderExtensionRegistry.register(extensionProvider)
        installed = true
    }

    internal static func registrationsChanged() {
        contextsLock.lock()
        let hasContexts = !readyFrameworks.isEmpty
        contextsLock.unlock()
        guard hasContexts else { return }
        A2UIRenderHelper.perform(onContextQueue: {
            contextsLock.lock()
            let frameworks = readyFrameworks
            contextsLock.unlock()
            for framework in frameworks { synchronizeRegistrations(frameworkName: framework) }
        })
    }

    internal static func contextReady(frameworkName: String?) {
        precondition(A2UIRenderHelper.isContextQueue(), "A2UI registry synchronization requires the Kuikly Context queue")
        let framework = frameworkName ?? ""
        contextsLock.lock()
        readyFrameworks.insert(framework)
        contextsLock.unlock()
        synchronizeRegistrations(frameworkName: framework)
    }

    private static func synchronizeRegistrations(frameworkName: String) {
        let framework: String? = frameworkName.isEmpty ? nil : frameworkName
        guard let views = A2UIFrameworkClassResolver.resolveSharedSingleton(
            objCName: "A2UICustomViewRegistryBridge", frameworkName: framework,
            as: A2UICustomViewRegistryBridgeProtocol.self
        ), let functions = A2UIFrameworkClassResolver.resolveSharedSingleton(
            objCName: "A2UICustomFunctionRegistryBridge", frameworkName: framework,
            as: A2UICustomFunctionRegistryBridgeProtocol.self
        ), let icons = A2UIFrameworkClassResolver.resolveSharedSingleton(
            objCName: "A2UIIconRegistryBridge", frameworkName: framework,
            as: A2UIIconRegistryBridgeProtocol.self
        ), let catalogs = A2UIFrameworkClassResolver.resolveSharedSingleton(
            objCName: "A2UICatalogRegistryBridge", frameworkName: framework,
            as: A2UICatalogRegistryBridgeProtocol.self
        ) else {
            NSLog("[A2UI] Registry bridges are unavailable in Kuikly framework %@", frameworkName)
            return
        }
        let next = A2UISurfaceView.registrationSnapshot()
        let previous = applied[frameworkName]
        for (key, binding) in previous?.catalogBindings ?? [:] where next.catalogBindings[key] != binding {
            catalogs.unregisterView(bindingJson: binding)
        }
        for name in previous?.viewNames ?? [] where !next.viewNames.contains(name) {
            views.unregister(viewName: name)
        }
        for key in (previous?.functions ?? [:]).keys where next.functions[key] == nil {
            functions.unregister(name: key)
        }
        for name in (previous?.icons ?? [:]).keys where next.icons[name] == nil {
            icons.unregisterIcon(name: name)
        }
        for name in next.viewNames { views.register(viewName: name) }
        for (_, entry) in next.functions { functions.register(name: entry.name, spec: entry.spec) }
        for (name, uri) in next.icons { icons.registerIcon(name: name, uri: uri) }
        for (_, binding) in next.catalogBindings { catalogs.registerView(bindingJson: binding) }
        applied[frameworkName] = next
    }
}

private final class A2UIIOSRenderExtension: NSObject, KuiklyRenderExtension {
    var extensionId: String { "com.tencent.kuikly.a2ui" }

    func viewFactory(forName name: String) -> KuiklyRenderViewFactory? {
        guard let creator = A2UISurfaceView.lookupViewCreator(viewName: name) else { return nil }
        return KuiklyRenderViewFactory(viewCreator: {
            guard let view = creator() as? (UIView & KuiklyRenderViewExportProtocol) else {
                preconditionFailure("A2UI custom view must implement KuiklyRenderViewExportProtocol: \(name)")
            }
            return view
        }, shadowCreator: nil)
    }

    func moduleFactory(forName name: String) -> KuiklyRenderModuleCreator? {
        guard name == "A2UIBridgeModule" else { return nil }
        return { A2UIBridgeModule() }
    }

    func prepareContext(code: Any, contextParam: KuiklyContextParam, instanceId: String) {
        guard let frameworkName = code as? String,
              contextParam.contextMode.modeId == KuiklyContextMode_Framework else { return }
        A2UIIOSRuntime.contextReady(frameworkName: frameworkName)
    }
}
