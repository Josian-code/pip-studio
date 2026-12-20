import Foundation

/// 内置工作进程只使用管道。凭据与本机路径不经过 WebView。
final class Worker {
    private let process = Process()
    private let input = Pipe()
    private let output = Pipe()
    private var buffer = Data()
    private(set) var stopping = false
    private(set) var busy = false
    let request: [String: String]
    var onEvent: (([String: Any]) -> Void)?
    var onExit: (() -> Void)?

    init(_ request: [String: String]) { self.request = request }

    func launch() throws {
        guard let tools = Bundle.main.executableURL?.deletingLastPathComponent(),
              let script = Bundle.main.url(forResource: "pip-connector", withExtension: "mjs") else {
            throw CocoaError(.fileNoSuchFile)
        }
        process.executableURL = tools.appendingPathComponent("node")
        process.arguments = [script.path, "desktop"]
        process.environment = Self.environment(tools)
        process.standardInput = input
        process.standardOutput = output
        process.standardError = FileHandle.nullDevice
        // 只在主线程交付消息，保证事件、确认和退出有序。
        try process.run()
        DispatchQueue.global(qos: .userInitiated).async { [self] in
            let handle = output.fileHandleForReading
            while true {
                let data = handle.availableData
                if data.isEmpty { break }
                DispatchQueue.main.async { self.receive(data) }
            }
            process.waitUntilExit()
            DispatchQueue.main.async { self.onExit?() }
        }
        send(request)
    }

    private static func environment(_ tools: URL) -> [String: String] {
        let home = FileManager.default.homeDirectoryForCurrentUser
        let nvm = home.appendingPathComponent(".nvm/versions/node")
        let versions = (try? FileManager.default.contentsOfDirectory(atPath: nvm.path)) ?? []
        let bins = versions.filter { $0.range(of: #"^v[0-9]+\.[0-9]+\.[0-9]+$"#, options: .regularExpression) != nil }
            .sorted { $0.compare($1, options: .numeric) == .orderedDescending }
            .map { nvm.appendingPathComponent($0 + "/bin").path }
        let standard = [tools.path, "/usr/bin", "/bin", "/usr/sbin", "/sbin", "/opt/homebrew/bin",
                        "/usr/local/bin", home.appendingPathComponent(".local/bin").path]
        let allowed = ["USER", "TMPDIR", "LANG", "LC_ALL", "HTTPS_PROXY", "HTTP_PROXY", "NO_PROXY", "SSL_CERT_FILE",
                       "CODEX_HOME", "OPENAI_API_KEY", "CLAUDE_CONFIG_DIR", "ANTHROPIC_API_KEY",
                       "CLAUDE_CODE_OAUTH_TOKEN", "DEEPSEEK_API_KEY"]
        var env = ProcessInfo.processInfo.environment.filter { allowed.contains($0.key) }
        env["PATH"] = (standard + bins).joined(separator: ":")
        env["HOME"] = home.path
        return env
    }

    func send(_ value: Any) {
        guard !stopping, var line = try? JSONSerialization.data(withJSONObject: value) else { return }
        line.append(10)
        do { try input.fileHandleForWriting.write(contentsOf: line) }
        catch { stop() }
    }

    private func receive(_ chunk: Data) {
        guard !stopping else { return }
        buffer.append(chunk)
        guard buffer.count <= 65536 else { stop(); return }
        while let end = buffer.firstIndex(of: 10) {
            let line = buffer.prefix(upTo: end)
            buffer.removeSubrange(...end)
            guard let event = (try? JSONSerialization.jsonObject(with: line)) as? [String: Any],
                  let type = event["type"] as? String else { stop(); return }
            if type == "running" { busy = true }
            if type == "idle" { busy = false }
            onEvent?(event)
        }
    }

    func stop() {
        guard !stopping else { return }
        stopping = true
        try? input.fileHandleForWriting.close()
    }
}
