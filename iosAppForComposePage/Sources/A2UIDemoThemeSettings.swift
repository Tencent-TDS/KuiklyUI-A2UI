import Foundation
import OpenKuiklyIOSRender
import A2UIDemo

final class A2UIDemoThemeSettings {
    struct ThemeOption {
        let name: String
        let url: URL?
    }
    static let shared = A2UIDemoThemeSettings()
    static let didChange = Notification.Name("A2UIDemoThemeSettingsDidChange")
    static let didFail = Notification.Name("A2UIDemoThemeSettingsDidFail")
    let themeOptions: [ThemeOption]
    private(set) var selectedThemeIndex = 0
    private(set) var colorMode = "light"
    private var themeRequest = 0
    private var modeRequest = 0

    private init() {
        let directory = Bundle.main.resourceURL?.appendingPathComponent("v1_0/theme_config")
        let pattern = try! NSRegularExpression(pattern: "^tokens([0-9]+)\\.json$")
        let files = directory.flatMap { try? FileManager.default.contentsOfDirectory(at: $0, includingPropertiesForKeys: nil) } ?? []
        let configured: [(Int, URL)] = files.compactMap { url in
            let name = url.lastPathComponent
            guard let match = pattern.firstMatch(in: name, range: NSRange(name.startIndex..., in: name)),
                  let range = Range(match.range(at: 1), in: name), let number = Int(name[range]) else { return nil }
            return (number, url)
        }.sorted { $0.0 == $1.0 ? $0.1.lastPathComponent < $1.1.lastPathComponent : $0.0 < $1.0 }
        themeOptions = [ThemeOption(name: "默认主题", url: nil)] + configured.map { ThemeOption(name: "主题\($0.0)", url: $0.1) }
    }

    func selectTheme(_ index: Int) {
        guard themeOptions.indices.contains(index) else { return }
        do {
            let url = try themeOptions[index].url ?? A2UIComposeAssets.localURL("v1_0/theme_config/default.json")
            let tokens = try String(contentsOf: url, encoding: .utf8)
            themeRequest += 1
            let request = themeRequest
            KuiklyRenderThreadManager.performOnContextQueue( {
                do {
                    try A2UIComposeIosHost.shared.setDefaultTheme(tokens: tokens)
                    DispatchQueue.main.async {
                        guard request == self.themeRequest else { return }
                        self.selectedThemeIndex = index
                        self.notifyChange()
                    }
                } catch {
                    DispatchQueue.main.async {
                        guard request == self.themeRequest else { return }
                        self.reportError(error.localizedDescription)
                    }
                }
            }, sync: false)
        } catch { reportError(error.localizedDescription) }
    }

    func selectColorMode(_ mode: String) {
        guard mode == "light" || mode == "dark" else { return }
        modeRequest += 1
        let request = modeRequest
        KuiklyRenderThreadManager.performOnContextQueue( {
            do {
                try A2UIComposeIosHost.shared.setColorMode(mode: mode)
                DispatchQueue.main.async {
                    guard request == self.modeRequest else { return }
                    self.colorMode = mode
                    self.notifyChange()
                }
            } catch {
                DispatchQueue.main.async {
                    guard request == self.modeRequest else { return }
                    self.reportError(error.localizedDescription)
                }
            }
        }, sync: false)
    }

    private func notifyChange() {
        NotificationCenter.default.post(name: Self.didChange, object: self)
    }
    private func reportError(_ message: String) {
        NotificationCenter.default.post(name: Self.didFail, object: self, userInfo: ["message": message])
    }
}
