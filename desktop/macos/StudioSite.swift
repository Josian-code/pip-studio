import Foundation

/// 工作台根地址由用户在本机指定。网页不能传入其它主机、路径、程序或环境变量。
struct StudioSite {
    let base: URL
    let endpoint: URL

    init?(_ address: String) {
        guard var parts = URLComponents(string: address.trimmingCharacters(in: .whitespacesAndNewlines)),
              let host = parts.host?.lowercased(), !host.isEmpty,
              let scheme = parts.scheme?.lowercased(),
              scheme == "https" || (scheme == "http" && ["localhost", "127.0.0.1", "[::1]"].contains(host)),
              parts.user == nil, parts.password == nil, parts.query == nil, parts.fragment == nil,
              (1...65535).contains(parts.port ?? 443),
              parts.percentEncodedPath.range(of: #"^(/[A-Za-z0-9_~-][A-Za-z0-9._~-]*)*/?$"#,
                                             options: .regularExpression) != nil else { return nil }
        parts.host = host
        parts.scheme = scheme
        if parts.port == (scheme == "https" ? 443 : 80) { parts.port = nil }
        if !parts.path.hasSuffix("/") { parts.path += "/" }
        guard let url = parts.url else { return nil }
        base = url
        endpoint = url.appendingPathComponent("execution/device/client")
    }

    func contains(_ url: URL?) -> Bool {
        guard let url, url.scheme == base.scheme, url.host == base.host, url.user == nil, url.password == nil,
              (url.port ?? defaultPort) == (base.port ?? defaultPort) else { return false }
        let path = base.path == "/" ? "" : base.path
        return url.path == path || url.path.hasPrefix(path + "/")
    }

    /// 文件仅来自当前部署路径，或受信主页面创建的同源 Blob。
    func allowsDownload(_ url: URL?) -> Bool {
        guard let url else { return false }
        if url.scheme != "blob" { return contains(url.standardized) }
        guard let source = URL(string: String(url.absoluteString.dropFirst(5))),
              source.user == nil, source.password == nil,
              let scheme = source.scheme, let host = source.host else { return false }
        return trusts(scheme: scheme, host: host, port: source.port ?? 0)
    }

    private var defaultPort: Int { base.scheme == "https" ? 443 : 80 }

    func trusts(scheme: String, host: String, port: Int) -> Bool {
        scheme == base.scheme && host == base.host && (port > 0 ? port : defaultPort) == (base.port ?? defaultPort)
    }

    func request(_ body: Any) -> [String: String]? {
        guard let data = body as? [String: String], let mode = data["mode"],
              ["pair", "setup", "resume"].contains(mode), data["endpoint"] == endpoint.absoluteString,
              data.count == (mode == "pair" ? 5 : 4) else { return nil }
        for key in ["workspaceId", "deviceId"] {
            guard let value = data[key], let id = Int64(value), id > 0, String(id) == value else { return nil }
        }
        if mode == "pair" {
            guard let code = data["code"], code.count == 24,
                  code.range(of: "^[0-9A-F]{24}$", options: .regularExpression) != nil else { return nil }
        }
        return data
    }
}
