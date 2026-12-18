import Foundation
import OpenKuiklyA2UIIOSRender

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

    private init() {
        let directory = Bundle.main.resourceURL?.appendingPathComponent("v1_0/theme_config")
        let pattern = try! NSRegularExpression(pattern: "^tokens([0-9]+)\\.json$")
        let files = directory.flatMap { try? FileManager.default.contentsOfDirectory(at: $0, includingPropertiesForKeys: nil) } ?? []
        let configured: [(Int, URL)] = files.compactMap { url in
            let name = url.lastPathComponent
            guard let match = pattern.firstMatch(in: name, range: NSRange(name.startIndex..., in: name)),
                  let range = Range(match.range(at: 1), in: name),
                  let number = Int(name[range]) else { return nil }
            return (number, url)
        }.sorted { $0.0 == $1.0 ? $0.1.lastPathComponent < $1.1.lastPathComponent : $0.0 < $1.0 }
        themeOptions = [ThemeOption(name: "默认主题", url: nil)] + configured.map {
            ThemeOption(name: "主题\($0.0)", url: $0.1)
        }
        A2UITheme.onError = { [weak self] message in
            DispatchQueue.main.async {
                guard let self = self else { return }
                if self.selectedThemeIndex != 0 {
                    self.selectedThemeIndex = 0
                    self.notifyChange()
                    self.applyDefaultTheme()
                }
                self.reportError(message)
            }
        }
    }

    func selectTheme(_ index: Int) {
        guard themeOptions.indices.contains(index), index != selectedThemeIndex else { return }
        do {
            let url = try themeURL(for: index)
            let tokens = try String(contentsOf: url, encoding: .utf8)
            A2UITheme.setDefaultTheme(tokens)
            selectedThemeIndex = index
            notifyChange()
        } catch {
            reportError(error.localizedDescription)
        }
    }

    func selectColorMode(_ mode: String) {
        guard (mode == "light" || mode == "dark"), mode != colorMode else { return }
        A2UITheme.setColorMode(mode)
        colorMode = mode
        notifyChange()
    }

    private func themeURL(for index: Int) throws -> URL {
        if let url = themeOptions[index].url { return url }
        guard let url = Bundle.main.url(forResource: "default", withExtension: "json", subdirectory: "v1_0/theme_config") else {
            throw NSError(domain: "A2UIDemoTheme", code: 1,
                          userInfo: [NSLocalizedDescriptionKey: "无法读取默认主题资源"])
        }
        return url
    }

    private func applyDefaultTheme() {
        do {
            A2UITheme.setDefaultTheme(try String(contentsOf: themeURL(for: 0), encoding: .utf8))
        } catch {
            reportError(error.localizedDescription)
        }
    }

    private func notifyChange() {
        NotificationCenter.default.post(name: Self.didChange, object: self)
    }

    private func reportError(_ message: String) {
        NotificationCenter.default.post(name: Self.didFail, object: self, userInfo: ["message": message])
    }
}
