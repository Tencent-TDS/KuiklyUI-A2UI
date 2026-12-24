import UIKit
import OpenKuiklyIOSRender
import A2UIDemo

enum A2UIComposeRenderViewSupport {
    static func prepare(pageName: String) {
        precondition(ComposePageRoutes.resolve(pageName) == pageName, "Unknown Compose page: \(pageName)")
        _ = KuiklyBaseView.isPageExist(withPageName: pageName, frameworkName: "A2UIDemo")
    }

    static func install() {
        KuiklyRenderThreadManager.performOnContextQueue( {
            A2UIComposeDemoPlatform.shared.localImageSource = { source in
                try? A2UIComposeAssets.imageDataURI(source)
            }
            A2UIComposeIosHost.shared.installFunctions { name, args in
                CustomFunctionComposeDemoViewController.invoke(name: name, argsJSON: args)
            }
        }, sync: false)
    }
}

enum A2UIComposeAssets {
    static let maximumImageBytes = 10 * 1024 * 1024

    static func localURL(_ path: String, bundle: Bundle = .main) throws -> URL {
        guard let root = bundle.resourceURL,
              !path.isEmpty, !path.hasPrefix("/"), !path.contains("\\"),
              !path.split(separator: "/", omittingEmptySubsequences: false).contains(where: { $0 == ".." || $0 == "." || $0.isEmpty }) else {
            throw NSError(domain: "A2UIComposeAssets", code: 1, userInfo: [NSLocalizedDescriptionKey: "Invalid asset path"])
        }
        let base = root.resolvingSymlinksInPath().standardizedFileURL
        let url = base.appendingPathComponent(path).resolvingSymlinksInPath().standardizedFileURL
        guard url.path.hasPrefix(base.path + "/") else {
            throw NSError(domain: "A2UIComposeAssets", code: 1, userInfo: [NSLocalizedDescriptionKey: "Asset escapes bundle"])
        }
        return url
    }

    static func imageDataURI(_ source: String) throws -> String {
        let data: Data
        if source.hasPrefix("assets://") {
            let url = try localURL(String(source.dropFirst("assets://".count)))
            let size = try url.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0
            guard size > 0, size <= maximumImageBytes else { throw invalidImage() }
            data = try Data(contentsOf: url)
        } else {
            guard source.hasPrefix("data:image/"), source.utf8.count <= maximumImageBytes * 4 / 3 + 128,
                  let comma = source.firstIndex(of: ","), source[..<comma].hasSuffix(";base64"),
                  let decoded = Data(base64Encoded: String(source[source.index(after: comma)...])) else { throw invalidImage() }
            data = decoded
        }
        guard !data.isEmpty, data.count <= maximumImageBytes, UIImage(data: data) != nil else { throw invalidImage() }
        return "data:image/png;base64," + data.base64EncodedString()
    }

    private static func invalidImage() -> NSError {
        NSError(domain: "A2UIComposeAssets", code: 2, userInfo: [NSLocalizedDescriptionKey: "Invalid or oversized image"])
    }
}
