import UIKit

@main
class AppDelegate: UIResponder, UIApplicationDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        A2UIComposeRenderViewSupport.install()
        _ = A2UIDemoThemeSettings.shared
        return true
    }
}

class SceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?

    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options connectionOptions: UIScene.ConnectionOptions) {
        guard let windowScene = scene as? UIWindowScene else { return }
        let window = UIWindow(windowScene: windowScene)
        let nav = UINavigationController(rootViewController: A2UIDemoListViewController())
        #if DEBUG
        if let page = ProcessInfo.processInfo.environment["A2UI_COMPOSE_TEST_PAGE"], ComposePageRoutes.resolve(page) != nil {
            nav.pushViewController(ComposePageDemoViewController(pageName: page), animated: false)
        }
        #endif
        nav.navigationBar.prefersLargeTitles = false
        window.rootViewController = nav
        self.window = window
        window.makeKeyAndVisible()
    }
}
