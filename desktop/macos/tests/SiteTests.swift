import Foundation

@main struct SiteTests {
    static func main() {
        for bad in ["http://studio.example/pip", "https://a:b@studio.example/", "https://studio.example/#home",
                    "file:///Users/private", "https://studio.example/pip/../", "https://studio.example/a%2fb/",
                    "https://studio.example/?token=demo", "http://127.0.0.1.example/"] {
            precondition(StudioSite(bad) == nil, bad)
        }
        for root in ["https://studio.example/pip", "http://127.0.0.1:5667/pip/", "http://localhost:5173/"] {
            let site = StudioSite(root)!
            precondition(site.contains(site.base))
            precondition(site.contains(site.base.appendingPathComponent("dashboard")))
            precondition(!site.contains(URL(string: "https://other.example/pip/")))
            precondition(!site.trusts(scheme: "https", host: "studio.example", port: 8000))
            if site.base.path != "/" { precondition(!site.contains(URL(string: "https://studio.example/pip-other/"))) }
            let request = ["mode":"pair", "endpoint":site.endpoint.absoluteString, "deviceId":"1",
                           "workspaceId":"22", "code":"0123456789ABCDEF01234567"]
            precondition(site.request(request) == request)
            for (key, value) in ["mode":"start", "endpoint":"https://other.example/execution/device/client",
                                 "args":"[]", "code":"000", "deviceId":"-1", "workspaceId":"0"] {
                var bad = request
                bad[key] = value
                precondition(site.request(bad) == nil, key)
            }
        }
        let studio = StudioSite("https://studio.example/pip/")!
        precondition(studio.allowsDownload(URL(string: "https://studio.example/pip/assets/connector/pip-connector.mjs")))
        precondition(studio.allowsDownload(URL(string: "blob:https://studio.example/7381b1e8-9c8b-4fca-b45a-95dc9de69692")))
        for bad in ["file:///tmp/a", "blob:null/123", "blob:https://other.example/123", "blob:http://studio.example/123",
                    "blob:https://user@studio.example/123", "https://studio.example/elsewhere/a",
                    "https://studio.example/pip/../other/a", "https://studio.example:444/pip/a"] {
            precondition(!studio.allowsDownload(URL(string: bad)), bad)
        }
        print("工作台地址、来源、下载与管道请求校验通过")
    }
}
