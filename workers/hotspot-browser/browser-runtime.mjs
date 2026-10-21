// A failed launch or a disconnected browser must never poison subsequent jobs.
export function createBrowserRuntime(chromium) {
  let pending;
  let browserServer;
  let currentBrowser;
  let healthy = true;
  let generation = 0;
  return {
    get healthy() { return healthy; },
    async get() {
      if (!pending) {
        const epoch = generation;
        const launch = (async () => {
          const server = await chromium.launchServer({
            headless: true,
            timeout: 10_000,
            args: ["--disable-dev-shm-usage", "--no-sandbox", "--disable-quic",
              "--force-webrtc-ip-handling-policy=disable_non_proxied_udp",
              "--proxy-bypass-list=<-loopback>"],
            proxy: { server: "http://127.0.0.1:9" },
          });
          if (epoch !== generation) { server.process()?.kill("SIGKILL"); throw new Error("browser_launch_cancelled"); }
          browserServer = server;
          try {
            const browser = await chromium.connect(server.wsEndpoint(), { timeout: 10_000 });
            if (epoch !== generation) { server.process()?.kill("SIGKILL"); throw new Error("browser_launch_cancelled"); }
            currentBrowser = browser;
            healthy = true;
            browser.once("disconnected", () => {
              if (pending === launch) { healthy = false; pending = undefined; currentBrowser = undefined; }
              server.close().catch(() => server.process()?.kill("SIGKILL"));
            });
            return browser;
          } catch (error) {
            server.process()?.kill("SIGKILL");
            throw error;
          }
        })();
        pending = launch;
        launch.catch(() => { if (pending === launch) { healthy = false; pending = undefined; } });
      }
      return pending;
    },
    kill(expectedBrowser) {
      // Late cleanup from an old context must not terminate its replacement.
      if (expectedBrowser && expectedBrowser !== currentBrowser) return;
      generation++;
      healthy = false;
      pending = undefined;
      currentBrowser = undefined;
      browserServer?.process()?.kill("SIGKILL");
      browserServer = undefined;
    },
  };
}

export async function closeContext(context, runtime) {
  let timer;
  const browser = context.browser();
  try {
    await Promise.race([
      context.close(),
      new Promise((resolve) => { timer = setTimeout(() => { if (browser) runtime.kill(browser); resolve(); }, 1_000); }),
    ]);
  } catch { /* Browser already exited. */ }
  finally { clearTimeout(timer); }
}
