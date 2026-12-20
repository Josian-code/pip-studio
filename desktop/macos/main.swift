import AppKit
import WebKit

private func confirm(_ title: String, _ detail: String, _ action: String, view: NSView? = nil) -> Bool {
    let alert = NSAlert()
    alert.messageText = title
    alert.informativeText = detail
    alert.accessoryView = view
    alert.addButton(withTitle: action)
    alert.addButton(withTitle: "取消")
    return alert.runModal() == .alertFirstButtonReturn
}

final class StudioApp: NSObject, NSApplicationDelegate, WKNavigationDelegate, WKUIDelegate, WKDownloadDelegate, WKScriptMessageHandlerWithReply {
    private var site: StudioSite?
    private var web: WKWebView!
    private var window: NSWindow!
    private var worker: Worker?
    private var next: [String: String]?
    private var prompting = false
    private var connectionError = false
    private let addressKey = "studioRoot"

    func applicationDidFinishLaunching(_ notification: Notification) {
        signal(SIGPIPE, SIG_IGN)
        NSApp.setActivationPolicy(.regular)
        let menu = NSMenu()
        let app = NSMenu()
        menu.addItem(withTitle: "Pip Studio", action: nil, keyEquivalent: "").submenu = app
        app.addItem(withTitle: "更换工作台…", action: #selector(changeSite), keyEquivalent: ",").target = self
        app.addItem(withTitle: "重新加载", action: #selector(refresh), keyEquivalent: "r").target = self
        app.addItem(withTitle: "暂停本机助手", action: #selector(pause), keyEquivalent: "").target = self
        app.addItem(.separator())
        app.addItem(withTitle: "退出 Pip Studio", action: #selector(NSApplication.terminate(_:)), keyEquivalent: "q")
        let edit = NSMenu(title: "编辑")
        menu.addItem(withTitle: "编辑", action: nil, keyEquivalent: "").submenu = edit
        for (title, action, key) in [("撤销","undo:","z"), ("重做","redo:","Z"), ("剪切","cut:","x"),
                                    ("拷贝","copy:","c"), ("粘贴","paste:","v"), ("全选","selectAll:","a")] {
            edit.addItem(withTitle: title, action: Selector(action), keyEquivalent: key)
        }
        NSApp.mainMenu = menu
        NSApp.activate(ignoringOtherApps: true)
        window = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 1280, height: 820),
                          styleMask: [.titled, .resizable, .closable, .miniaturizable], backing: .buffered, defer: false)
        window.isReleasedWhenClosed = false
        window.title = "Pip Studio"
        window.minSize = NSSize(width: 680, height: 520)
        window.center()
        if let address = UserDefaults.standard.string(forKey: addressKey), let saved = StudioSite(address) {
            open(saved)
        } else { changeSite() }
    }

    @objc private func changeSite() {
        guard !prompting else { return }
        prompting = true
        defer { prompting = false }
        let field = NSTextField(frame: NSRect(x: 0, y: 0, width: 380, height: 26))
        field.stringValue = site?.base.absoluteString ?? ""
        field.placeholderString = "https://studio.example.com/pip/"
        var detail = "请输入你信任的 Pip 工作台根地址，保留部署路径（如 /pip/）。仅允许 HTTPS 或本机开发地址。切换地址会暂停当前本机助手。"
        while confirm("连接 Pip Studio", detail, "打开工作台", view: field) {
            if let value = StudioSite(field.stringValue) {
                if worker?.busy == true && !confirm("本机助手还在执行", "切换地址会中断本轮。", "继续切换") { return }
                next = nil
                worker?.stop()
                UserDefaults.standard.set(value.base.absoluteString, forKey: addressKey)
                open(value)
                return
            }
            detail = "请检查地址。使用工作台根路径，不要包含登录信息、参数或 # 后的页面地址。"
        }
        if site == nil { NSApp.terminate(nil) }
    }

    // 唤起链接只激活窗口，地址、空间与一次性码都不从外部 URL 读取。
    func application(_ application: NSApplication, open urls: [URL]) {
        guard urls.contains(where: { $0.absoluteString == "pipstudio://connect" }) else { return }
        NSApp.activate(ignoringOtherApps: true)
        window?.makeKeyAndOrderFront(nil)
        if worker == nil && window != nil { status("在工作台选择助手，点击「连接这台 Mac」") }
    }

    private func open(_ site: StudioSite) {
        web?.configuration.userContentController.removeScriptMessageHandler(forName: "pipAssistant", contentWorld: .page)
        web?.navigationDelegate = nil
        web?.uiDelegate = nil
        self.site = site
        let config = WKWebViewConfiguration()
        config.userContentController.addScriptMessageHandler(self, contentWorld: .page, name: "pipAssistant")
        web = WKWebView(frame: window.contentLayoutRect, configuration: config)
        web.navigationDelegate = self
        web.uiDelegate = self
        window.contentView = web
        window.makeKeyAndOrderFront(nil)
        status("未启动本机助手")
        web.load(URLRequest(url: site.base))
    }

    private func status(_ value: String) { window.subtitle = (site?.base.absoluteString ?? "") + "   ·   " + value }

    @objc private func refresh() {
        if web?.url != nil { web.reload() }
        else if let site { open(site) }
    }

    @objc private func pause() {
        if worker?.busy == true && !confirm("本机助手还在执行", "暂停会中断本轮。", "暂停") { return }
        next = nil
        worker?.stop()
    }

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool { true }
    func applicationWillTerminate(_ notification: Notification) { worker?.stop() }

    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                 decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        guard let url = action.request.url else { decisionHandler(.cancel); return }
        let trusted = webView === web && action.sourceFrame.isMainFrame && site?.contains(webView.url) == true
            && site?.contains(action.sourceFrame.request.url) == true
        if action.shouldPerformDownload {
            decisionHandler(trusted && site?.allowsDownload(url) == true ? .download : .cancel)
        } else if action.targetFrame?.isMainFrame == false {
            decisionHandler(.allow)
        } else if site?.contains(url) == true {
            if action.targetFrame == nil { webView.load(action.request); decisionHandler(.cancel) }
            else { decisionHandler(.allow) }
        } else {
            decisionHandler(.cancel)
            guard trusted, url.user == nil, url.password == nil, ["http", "https"].contains(url.scheme ?? ""),
                  let host = url.host else { return }
            if action.navigationType == .linkActivated || (action.targetFrame == nil && !prompting &&
                confirm("在浏览器打开外部页面？", host, "打开")) {
                NSWorkspace.shared.open(url)
            }
        }
    }

    func webView(_ webView: WKWebView, decidePolicyFor response: WKNavigationResponse,
                 decisionHandler: @escaping (WKNavigationResponsePolicy) -> Void) {
        guard response.isForMainFrame else { decisionHandler(.allow); return }
        let url = response.response.url
        let disposition = (response.response as? HTTPURLResponse)?.value(forHTTPHeaderField: "Content-Disposition")
        if !response.canShowMIMEType || disposition?.lowercased().hasPrefix("attachment") == true {
            decisionHandler(webView === web && site?.contains(webView.url) == true &&
                            site?.allowsDownload(url) == true ? .download : .cancel)
        } else { decisionHandler(site?.contains(url) == true ? .allow : .cancel) }
    }

    func webView(_ webView: WKWebView, navigationAction: WKNavigationAction, didBecome download: WKDownload) {
        download.delegate = self
    }

    func webView(_ webView: WKWebView, navigationResponse: WKNavigationResponse, didBecome download: WKDownload) {
        download.delegate = self
    }

    func download(_ download: WKDownload, willPerformHTTPRedirection response: HTTPURLResponse,
                  newRequest request: URLRequest, decisionHandler: @escaping (WKDownload.RedirectPolicy) -> Void) {
        decisionHandler(download.webView === web && site?.allowsDownload(request.url) == true ? .allow : .cancel)
    }

    func download(_ download: WKDownload, decideDestinationUsing response: URLResponse, suggestedFilename: String,
                  completionHandler: @escaping (URL?) -> Void) {
        guard download.webView === web, site?.contains(web.url) == true,
              site?.allowsDownload(response.url) == true, !prompting, window.attachedSheet == nil else {
            completionHandler(nil)
            return
        }
        let panel = NSSavePanel()
        let name = (suggestedFilename as NSString).lastPathComponent
        panel.nameFieldStringValue = name.isEmpty || name.hasPrefix(".") ? "Pip-下载" : name
        panel.isExtensionHidden = false
        panel.canCreateDirectories = true
        panel.beginSheetModal(for: window) { result in
            guard result == .OK, download.webView === self.web, let file = panel.url, file.isFileURL else {
                completionHandler(nil)
                return
            }
            // WebKit 要求目标文件不存在，不代替用户删除旧文件。
            guard !FileManager.default.fileExists(atPath: file.path) else {
                completionHandler(nil)
                self.status("文件已存在，请重新下载并选择新的文件名")
                return
            }
            completionHandler(file)
        }
    }

    func download(_ download: WKDownload, didFailWithError error: Error, resumeData: Data?) {
        if download.webView === web && (error as NSError).code != NSURLErrorCancelled {
            status("下载未完成，请核对文件名和保存位置后重新下载")
        }
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        guard (error as NSError).code != NSURLErrorCancelled else { return }
        status("工作台暂时无法打开，请检查网络或更换地址")
        if confirm("暂时无法连接工作台", "请核对地址和网络。可以从 Pip Studio 菜单更换地址。", "重新加载") { refresh() }
    }

    func webView(_ webView: WKWebView, runOpenPanelWith parameters: WKOpenPanelParameters,
                 initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping ([URL]?) -> Void) {
        guard frame.isMainFrame, site?.contains(frame.request.url) == true else { completionHandler(nil); return }
        let panel = NSOpenPanel()
        panel.allowsMultipleSelection = parameters.allowsMultipleSelection
        panel.beginSheetModal(for: window) { response in completionHandler(response == .OK ? panel.urls : nil) }
    }

    func userContentController(_ userContentController: WKUserContentController,
                               didReceive message: WKScriptMessage, replyHandler: @escaping (Any?, String?) -> Void) {
        let frame = message.frameInfo
        let origin = frame.securityOrigin
        guard message.webView === web, frame.isMainFrame, let site, site.contains(web.url),
              site.contains(frame.request.url), site.trusts(scheme: origin.protocol, host: origin.host, port: origin.port),
              !prompting, next == nil else { replyHandler(nil, "请在已连接的工作台主窗口操作。"); return }
        if let command = message.body as? String, command == "pause" {
            worker?.stop()
            replyHandler(true, nil)
            return
        }
        guard let request = site.request(message.body), let mode = request["mode"], let space = request["workspaceId"] else {
            replyHandler(nil, "请核对工作台根地址及空间。桌面连接需要同路径部署。"); return
        }
        guard worker?.busy != true else { replyHandler(nil, "本机助手正在执行，请先等待本轮结束。"); return }
        prompting = true
        defer { prompting = false }
        let detail = site.base.absoluteString + "\n空间 " + space +
            "\n只检查受支持的程序及登录状态。网页确认发送的文字将交给你允许的程序，可能调用外部收费模型。结果会同步回本空间。" +
            (worker == nil ? "" : "\n当前本机连接将暂停。")
        let title = mode == "resume" ? "恢复这台 Mac 的连接？" : "允许检测本机助手？"
        guard confirm(title, detail, mode == "resume" ? "恢复" : "检测程序") else { replyHandler(false, nil); return }
        if let worker {
            next = request
            worker.stop()
        } else { launch(request) }
        replyHandler(true, nil)
    }

    private func launch(_ request: [String: String]) {
        let current = Worker(request)
        worker = current
        connectionError = false
        status("正在连接本机助手…")
        current.onEvent = { [weak self] event in self?.receive(event) }
        current.onExit = { [weak self, weak current] in
            guard let self, self.worker === current else { return }
            self.worker = nil
            if let request = self.next {
                self.next = nil
                self.launch(request)
            } else if !self.connectionError { self.status("本机助手已暂停") }
        }
        do { try current.launch() }
        catch {
            worker = nil
            showError("无法启动内置连接器，请检查应用是否完整。")
        }
    }

    private func receive(_ event: [String: Any]) {
        guard let worker, !worker.stopping, let type = event["type"] as? String else { return }
        switch type {
        case "choose":
            guard let choices = event["choices"] as? [[String: Any]], choices.count == 3 else { worker.stop(); return }
            let view = NSStackView()
            view.orientation = .vertical
            view.alignment = .leading
            view.spacing = 8
            var options: [(NSButton, String)] = []
            for item in choices {
                guard let id = item["provider"] as? String, let title = item["title"] as? String,
                      let state = item["status"] as? String else { worker.stop(); return }
                let label = [title, item["version"] as? String ?? "", state].filter { !$0.isEmpty }.joined(separator: " · ")
                let box = NSButton(checkboxWithTitle: label, target: nil, action: nil)
                box.isEnabled = item["compatible"] as? Bool == true
                box.state = box.isEnabled && item["enabled"] as? Bool == true ? .on : .off
                options.append((box, id))
                view.addArrangedSubview(box)
                if let path = item["path"] as? String, !path.isEmpty {
                    let text = NSTextField(wrappingLabelWithString: path)
                    text.font = .systemFont(ofSize: 11)
                    text.textColor = .secondaryLabelColor
                    text.preferredMaxLayoutWidth = 430
                    text.widthAnchor.constraint(equalToConstant: 430).isActive = true
                    view.addArrangedSubview(text)
                }
            }
            view.frame.size = view.fittingSize
            let replacing = event["replacing"] as? Bool == true
            let notice = (replacing ? "继续会替换本机的旧绑定，请先在原工作台解除旧设备。\n" : "") +
                "请核对程序位置。只启用你信任的程序。路径保留在本机，Pip 只接收启用程序的版本和状态。"
            prompting = true
            let allowed = confirm("选择允许使用的助手", notice, replacing ? "替换并连接" : "保存并连接", view: view)
            defer { prompting = false }
            guard allowed else { worker.stop(); return }
            let archive = event["pending"] as? Bool == true
            if archive && !confirm("上次任务还有待核对的结果", "建议先取消，再恢复旧连接。仅在核实原任务且原绑定已失效后换绑。回执会留在本机归档，无法再自动补传。", "归档并换绑") {
                worker.stop()
                return
            }
            worker.send(["enabled": options.filter { $0.0.state == .on }.map { $0.1 }, "archive": archive] as [String: Any])
        case "verification":
            if let code = event["verification"] as? String { status("请在工作台核对这 6 位数字   " + code) }
        case "connected", "idle": status("本机助手已连接")
        case "running": status("本机助手执行中")
        case "offline": status("正在重新连接…")
        case "error": showError(event["message"] as? String ?? "连接未完成。")
        default: worker.stop()
        }
    }

    private func showError(_ detail: String) {
        connectionError = true
        status("本机助手未连接")
        let alert = NSAlert()
        alert.messageText = "本机助手未连接"
        alert.informativeText = detail
        alert.beginSheetModal(for: window)
    }
}

let app = NSApplication.shared
let delegate = StudioApp()
app.delegate = delegate
app.run()
