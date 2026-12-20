#!/usr/bin/env node
// Pip 连接器 · Node.js 22+，只依赖内置模块。直接运行或由桌面主进程导入。
import { spawn } from "node:child_process";
import { randomBytes, createHash } from "node:crypto";
import { constants } from "node:fs";
import { access, chmod, lstat, mkdir, mkdtemp, open, readFile, realpath, rename, rm, stat, writeFile } from "node:fs/promises";
import { homedir, tmpdir } from "node:os";
import { delimiter, dirname, isAbsolute, join, resolve } from "node:path";
import { createInterface } from "node:readline/promises";
import { setTimeout as delay } from "node:timers/promises";
import { fileURLToPath } from "node:url";

const states = { ready: "可使用", unauthorized: "待登录", unverified: "待本机确认", missing: "未发现",
  disabled: "未启用", incompatible: "缺少受限运行能力", error: "检测失败" };
const isWindows = process.platform === "win32";
const root = resolve(process.env.PIP_CONNECTOR_DIR || join(homedir(), ".pip-connector"));
const hash = (value) => createHash("sha256").update(value).digest("hex");
const random = () => randomBytes(32).toString("hex");
const limit = 64000;
const disabled = ["shell_tool","unified_exec","apps","plugins","hooks","computer_use","multi_agent",
  "multi_agent_v2","view_image","image_generation","js_repl","memories"];
// Pip 已经保存会话标题。禁用 Harness 的标题生成，避免同一请求额外调用一次模型。
const dshOff = ["session-title-llm","session-telemetry-otel","tool-plugin-manager","tool-bash","tool-pwsh","tool-jobs","tool-fs","tool-fs-search",
  "tool-skill","tool-agent-team","tool-subagent-control","tool-subagent","tool-subagent-fork","tool-workflow",
  "tool-todo","tool-goal","tool-web","upstream-skills","agent-instructions","skill-filesystem","mcp-resources",
  "remote-access","web-fetch-http","web-search-deepseek","attachment-local","plugin-manager"];
const dshPatch = dshOff.map(id => "- id: " + id + "\n  disabled: true").join("\n") + "\n";

function fail(reason) {
  return Object.assign(new Error(reason), { safe: true });
}
function safeMessage(err) {
  return err?.safe ? err.message : "操作未完成，请检查本机权限和网络连接。";
}
function validateEndpoint(value) {
  const endpoint = new URL(value.includes("://") ? value : decodeURIComponent(value));
  const local = ["localhost", "127.0.0.1", "[::1]"].includes(endpoint.hostname);
  if (!(endpoint.protocol === "https:" || (local && endpoint.protocol === "http:")) ||
      endpoint.username || endpoint.password || endpoint.search || endpoint.hash ||
      !endpoint.pathname.endsWith("/execution/device/client")) throw fail("无效的配对地址，请从 Pip 重新复制。");
  return endpoint.href;
}
async function privateDirectory() {
  await mkdir(root, { mode: 0o700, recursive: true });
  const info = await lstat(root);
  if (!info.isDirectory() || (!isWindows && info.uid !== process.getuid())) throw fail("请检查连接器目录权限。");
  if (!isWindows) await chmod(root, 0o700);
}
async function save(file, value) {
  const temp = join(root, ".sync-" + random());
  await writeFile(temp, JSON.stringify(value), { mode: 0o600, flag: "wx", flush: true });
  await rename(temp, join(root, file));
}
async function load(file, fallback = null) {
  try {
    const path = join(root, file);
    const info = await lstat(path);
    if (!info.isFile() || (!isWindows && (info.mode & 0o077 || info.uid !== process.getuid()))) {
      throw fail("请检查连接器本地记录的文件权限。");
    }
    return JSON.parse(await readFile(path, "utf8"));
  } catch (error) {
    if (error.code === "ENOENT") return fallback;
    throw error;
  }
}
async function locate(provider, selected) {
  if (!ids.includes(provider) || (selected && !isAbsolute(selected))) return null;
  const name = adapters[provider].program;
  const dirs = [...(process.env.PATH || "").split(delimiter), join(homedir(), ".local", "bin"),
    "/usr/local/bin", "/opt/homebrew/bin", dirname(process.execPath)];
  if (process.platform === "darwin" && provider === "deepseek") {
    for (const apps of ["/Applications", join(homedir(), "Applications")]) {
      dirs.push(join(apps, "DeepSeek Harness.app", "Contents", "Resources", "runtime", "cli", "bin"));
    }
  }
  const paths = selected ? [selected] : dirs.filter(isAbsolute).map(dir => join(dir, name + (isWindows ? ".exe" : "")));
  for (const path of paths) {
    try {
      await access(path, constants.X_OK);
      const target = await realpath(path);
      const info = await stat(target);
      if (!info.isFile() || (isWindows && !/\.exe$/i.test(target)) || (!isWindows && (info.mode & 0o002))) continue;
      // 保留原始启动名，部分已签名的启动器通过它选择运行模式。
      return { path, identity: hash(JSON.stringify([target, info.dev, info.ino, info.size, info.mtimeMs])) };
    } catch { /* next location */ }
  }
  return null;
}
function environment(provider, cwd) {
  const allowed = ["PATH","HOME","USER","USERPROFILE","LOCALAPPDATA","APPDATA","SystemRoot","WINDIR",
    "LANG","LC_ALL","TMPDIR","TEMP","TMP","HTTPS_PROXY","HTTP_PROXY","NO_PROXY","SSL_CERT_FILE"];
  const env = { NO_COLOR:"1", TERM:"dumb" };
  for (const key of [...allowed, ...adapters[provider].environment]) if (process.env[key]) env[key] = process.env[key];
  if (provider === "deepseek") {
    env.DSH_HOME = join(cwd, "dsh");
    env.DSH_PERMISSION_MODE = "read-only";
  }
  return env;
}
function run(path, args, provider, cwd, { text = "", timeout = 9000, signal, maxBytes = 350000 } = {}) {
  return new Promise((finish) => {
    let stdout = "", stderr = "", bytes = 0, reason = "";
    if (signal?.aborted) { finish({ failure: "canceled" }); return; }
    const child = spawn(path, args, { cwd, env: environment(provider, cwd), shell: false,
      detached: !isWindows, windowsHide: true, stdio: ["pipe","pipe","pipe"] });
    const kill = (failure) => {
      if (reason) return;
      reason = failure;
      if (child.pid && !isWindows) {
        try { process.kill(-child.pid, "SIGKILL"); return; } catch { /* already closed */ }
      }
      child.kill("SIGKILL");
    };
    const cancel = () => kill("canceled");
    const timer = setTimeout(() => kill("timeout"), timeout);
    signal?.addEventListener("abort", cancel, { once:true });
    child.stdin.on("error", () => {});
    child.on("error", () => { reason = "unavailable"; });
    for (const [stream, isOut] of [[child.stdout, true],[child.stderr, false]]) {
      stream.setEncoding("utf8");
      stream.on("data", (chunk) => {
        bytes += Buffer.byteLength(chunk);
        if (bytes > maxBytes) { kill("overflow"); return; }
        if (isOut) stdout += chunk;
        else stderr += chunk;
      });
    }
    child.on("close", code => {
      clearTimeout(timer);
      signal?.removeEventListener("abort", cancel);
      finish({ stdout, stderr, code, failure: reason });
    });
    child.stdin.end(text);
  });
}
async function temporary(action) {
  const dir = await mkdtemp(join(tmpdir(), "pip-text-"));
  try { return await action(dir); }
  finally { await rm(dir, { recursive:true, force:true }); }
}
function dshArgs(path) {
  return ["--profile","headless","--patch",path];
}
async function restrictedDsh(path, dir) {
  const overlay = join(dir, "text-only.yml");
  await writeFile(overlay, dshPatch, { mode: 0o600, flag:"wx" });
  const prefix = dshArgs(overlay);
  const result = await run(path,[...prefix,"--dump-config"],"deepseek",dir);
  if (result.code !== 0) return null;
  const byId = new Map(result.stdout.split(/^- id: /m).slice(1).map(block => [block.split("\n")[0].trim(),block]));
  if (!byId.has("headless-runner") || dshOff.some(id => !/^ {2}disabled: true$/m.test(byId.get(id) || ""))) return null;
  for (const [key, block] of byId) {
    if (/^tool-(?!registry-|result-pruner)/.test(key) && !/^ {2}disabled: true$/m.test(block)) return null;
  }
  return prefix;
}
function codexArgs() {
  return ["exec","--ephemeral","--ignore-user-config","--ignore-rules","--skip-git-repo-check",
    "--sandbox","read-only","--color","never","-c",'web_search="disabled"',"-c","mcp_servers={}",
    ...disabled.flatMap(name => ["--disable",name]),"-"];
}
const claudeArgs = ["--print","--safe-mode","--disable-slash-commands","--restricted","--tools","","--strict-mcp-config","--no-session-persistence",
  "--permission-mode","dontAsk","--output-format","text"];

// 仅在受信任的本机代码中注册适配器。网络协议没有命令、参数、路径、环境变量或工具配置字段。
const adapters = Object.freeze({
  codex: {
    title:"Codex", program:"codex", environment:["CODEX_HOME","OPENAI_API_KEY"],
    async check(inspect, _path, _dir, _version, login) {
      const help = await inspect(["exec","--help"]);
      if (help.code !== 0 || !["--ignore-user-config","--ephemeral","--ignore-rules","--sandbox"]
        .every(arg => help.stdout.includes(arg))) return "incompatible";
      const flags = await inspect(["features","list"]);
      if (flags.code !== 0 || disabled.some(name => !flags.stdout.split("\n")
        .some(line => line.startsWith(name + " ")))) return "incompatible";
      if (!login) return "unverified";
      const result = await inspect(["login","status"]);
      return result.code === 0 ? "ready" : result.code === 1 ? "unauthorized" : "unverified";
    },
    args:codexArgs,
  },
  claude: {
    title:"Claude Code", program:"claude", environment:["CLAUDE_CONFIG_DIR","ANTHROPIC_API_KEY","CLAUDE_CODE_OAUTH_TOKEN"],
    async check(inspect, _path, _dir, _version, login) {
      const help = await inspect(["--help"]);
      if (help.code !== 0 || !["--safe-mode","--disable-slash-commands","--restricted","--strict-mcp-config","--tools","--no-session-persistence","dontAsk"]
        .every(arg => help.stdout.includes(arg))) return "incompatible";
      if (!login) return "unverified";
      const result = await inspect(["auth","status","--json"]);
      try { return result.code === 0 && JSON.parse(result.stdout).loggedIn === true ? "ready" : "unauthorized"; }
      catch { return "unverified"; }
    },
    args:() => claudeArgs,
  },
  deepseek: {
    title:"DeepSeek Harness", program:"dsh", environment:["DEEPSEEK_API_KEY"],
    async check(inspect, path, dir, version, login) {
      if (version !== "0.3.0-rc.3") return "incompatible";
      const prefix = await restrictedDsh(path,dir);
      if (!prefix) return "incompatible";
      const help = await inspect([...prefix,"--help"]);
      if (help.code !== 0 || !help.stdout.includes("--approval-policy")) return "incompatible";
      return !login ? "unverified" : process.env.DEEPSEEK_API_KEY ? "ready" : "unauthorized";
    },
    async args(path,dir) {
      const prefix = await restrictedDsh(path,dir);
      return prefix ? [...prefix,"--permission-mode","read-only","--approval-policy","never","-"] : null;
    },
  },
});
const ids = Object.keys(adapters);

async function probe(provider, config = {}, checkLogin = true) {
  const missing = {provider, version:"", status:"missing"};
  const found = await locate(provider, config.path);
  if (!found) return missing;
  if (config.identity && config.identity !== found.identity) return { ...missing, status:"unverified" };
  return temporary(async dir => {
    const inspect = (args) => run(found.path,args,provider,dir);
    const version = await inspect(["--version"]);
    const versionLabel = version.stdout?.match(/\d+\.\d+\.\d+(?:-[\w.]+)?/)?.[0]?.slice(0,48) || "";
    const item = { provider, version:versionLabel, status:"error", ...found };
    if (version.code !== 0 || !versionLabel) return item;
    item.status = "incompatible";
    const adapter = adapters[provider];
    item.status = await adapter.check(inspect, found.path, dir, versionLabel, checkLogin);
    if (item.status === "incompatible") return item;
    if (!checkLogin) item.status = "unverified";
    return item;
  });
}
export async function detectAgents(settings = {}, checkLogin = false) {
  return Promise.all(ids.map(async provider => {
    try {
      if (settings[provider]?.enabled === false) return { provider, version:"", status:"disabled" };
      return await probe(provider, settings[provider], checkLogin);
    } catch { return { provider, version:"", status:"error" }; }
  }));
}
function validateTask(task) {
  return task && ids.includes(task.provider) && typeof task.prompt === "string" && task.prompt.trim() &&
    task.prompt.length <= 52000 && !task.prompt.includes("\0") &&
    /^[a-zA-Z0-9_-]{8,80}$/.test(task.requestId) && /^[a-f0-9-]{36}$/.test(task.receipt)
    && Number.isInteger(task.timeoutSeconds) && task.timeoutSeconds > 0 && task.timeoutSeconds <= 180;
}
export async function executeText(task, settings, signal) {
  if (!validateTask(task)) return { failure:"unavailable" };
  const selected = settings[task.provider];
  if (!selected?.enabled || !selected.path || !selected.identity) return { failure:"unavailable" };
  const current = await locate(task.provider, selected.path);
  if (selected.identity !== current?.identity) return { failure:"unavailable" };
  return temporary(async dir => {
    const args = await adapters[task.provider].args(current.path, dir);
    if (!args) return {failure:"unavailable"};
    const result = await run(current.path, args, task.provider, dir, {
      text:task.prompt, timeout:task.timeoutSeconds * 1000, signal, maxBytes:1024*1024,
    });
    if (result.failure) return { failure:result.failure };
    if (result.code !== 0 || !result.stdout.trim()) {
      return { failure:/unauthorized|login required|not logged in|invalid api key|401/i.test(result.stderr)
        ? "unauthorized" : "failed" };
    }
    // 三个文本 CLI 追加一行结束符。只去掉这一个，保留模型返回的缩进和段落边界。
    const text = result.stdout.replace(/\r?\n$/, "");
    return text.length > limit || text.includes("\0") ? {failure:"overflow"} : {text};
  });
}

const deviceFile = "device.json";
const pendingFile = "pending.json";
const closed = () => fail("连接已失效或设备权限已变化，请回到 Pip 核对授权，必要时重新配对。");
const sleeping = (ms, signal) => delay(ms, undefined, { signal }).catch(() => {});

async function post(device, body, signal) {
  const endpoint = validateEndpoint(device.endpoint);
  if (!/^[0-9a-f]{64}$/.test(device.token)) throw closed();
  const response = await fetch(endpoint, {
    method:"POST", redirect:"manual", cache:"no-store", credentials:"omit",
    signal:AbortSignal.any([signal, AbortSignal.timeout(10000)]),
    headers:{ "Content-Type":"application/json", "X-Pip-Device":device.token },
    body:JSON.stringify(body),
  });
  if (response.status >= 500 || [408,429].includes(response.status)) throw new Error("offline");
  if (!response.ok || !response.body || !response.headers.get("content-type")?.includes("application/json")) throw closed();
  const chunks = [];
  let count = 0;
  for await (const chunk of response.body) {
    count += chunk.byteLength;
    if (count > 512 * 1024) throw closed();
    chunks.push(chunk);
  }
  const { code, data } = JSON.parse(Buffer.concat(chunks).toString("utf8"));
  if (code === 19007) throw fail("配对码不正确或已过期，请在网页重新生成。");
  if (code === 19009 && ["finish","check"].includes(body.action)) {
    throw fail("平台无法确认原任务，请在网页核对结果。连接器已暂停，未再次执行。");
  }
  if (code !== 200 || !data || !/^\d{1,20}$/.test(data.deviceId) || !/^\d{1,20}$/.test(data.workspaceId) ||
      (device.deviceId && (device.deviceId !== data.deviceId || device.workspaceId !== data.workspaceId)) ||
      !["paired","proposed","running","stop","closed"].includes(data.state)) throw closed();
  return data;
}

function show(agent) {
  console.log([adapters[agent.provider].title, agent.version, states[agent.status], agent.path].filter(Boolean).join(" · "));
}

// 仅在用户主动打开授权界面时重新寻找已移动的程序。心跳、恢复连接与执行都必须核对旧路径和身份。
async function reviewAgents(previous = {}) {
  const selected = {};
  for (const id of ids) {
    const path = previous[id]?.path;
    if (path && await locate(id, path)) selected[id] = { path };
  }
  return detectAgents(selected, true);
}

async function configure(ask, previous = {}) {
  if (!/^y$/i.test(await ask("允许在本机检测三个受支持程序的版本、兼容性及登录状态？[y/N] "))) {
    throw fail("已取消检测。");
  }
  const agents = await reviewAgents(previous);
  console.log("Pip 只会收到启用程序的名称、版本和状态。程序可能调用收费的外部模型。");
  const settings = {};
  for (let agent of agents) {
    const {provider} = agent;
    show(agent);
    const choice = await ask("输入 y 启用，或输入其他程序的绝对路径重新检测，直接回车关闭此项：");
    if (isAbsolute(choice)) {
      agent = await probe(provider, { path:choice });
      show(agent);
      if (!/^y$/i.test(await ask("启用这个程序？[y/N] "))) agent = null;
    } else if (!/^y$/i.test(choice)) agent = null;
    if (agent && ["ready","unauthorized","unverified"].includes(agent.status) && agent.identity) {
      settings[provider] = { enabled:true, path:agent.path, identity:agent.identity };
    } else {
      if (agent) console.log("暂时无法启用，请检查安装位置和版本后再运行 setup。");
      settings[provider] = { enabled:false };
    }
  }
  return settings;
}

async function enroll(endpoint, ask, signal, previous) {
  console.log("请确认这是你信任的 Pip 网站", new URL(endpoint).origin);
  console.log("配对后，网页确认发送的文字将自动交给你启用的本机程序，结果会同步到该空间。");
  if (previous && !/^y$/i.test(await ask("当前已有绑定，请在原网页解除旧设备。要在本机换绑吗？[y/N] "))) {
    throw fail("已保留原绑定。");
  }
  const archive = Boolean(await load(pendingFile));
  if (archive && await ask("上次任务仍有待核对结果。请先在原工作台核对并尝试 start 恢复。原绑定已失效时可输入 ARCHIVE，将回执留在本机归档，停止补传并换绑：") !== "ARCHIVE") {
    throw fail("已保留原任务，未换绑。");
  }
  const settings = await configure(ask, previous?.settings);
  const name = await ask("给电脑起一个名称（默认 我的电脑）：") || "我的电脑";
  if (!/^[\p{L}\p{N} ._()’-]{1,60}$/u.test(name)) throw fail("名称请使用 1 到 60 个文字、数字、空格或常用连接符。");
  const code = (await ask("在网页生成配对码，粘贴到这里：")).toUpperCase().replace(/\s/g,"");
  if (!/^[A-F0-9]{24}$/.test(code)) throw fail("请粘贴网页显示的完整配对码。");
  return register(endpoint, name, settings, code, signal, null, archive);
}

async function register(endpoint, name, settings, code, signal, expected, archive) {
  const pending = await load(pendingFile);
  if (pending && !archive) throw fail("本机仍有待核对结果。请先恢复原连接，完成后再换绑。");
  const device = { endpoint, name, settings, token:random() };
  const info = await post(device, {action:"join", code, name}, signal);
  if (info.state !== "proposed" || !/^\d{6}$/.test(info.verification)) throw closed();
  if (expected && (info.deviceId !== expected.deviceId || info.workspaceId !== expected.workspaceId)) throw closed();
  device.deviceId = info.deviceId;
  device.workspaceId = info.workspaceId;
  if (pending) await rename(join(root,pendingFile),join(root,"archived-" + random() + ".json"));
  await save(deviceFile, device);
  console.log("空间",device.workspaceId,"·",name,"· 核对码",info.verification,"。请在网页核对后确认。");
  return device;
}

async function perform(device, task, signal) {
  if (!validateTask(task)) throw fail("任务格式不受支持，未启动任何程序。");
  const receipt = {requestId:task.requestId, receipt:task.receipt};
  const pending = {deviceId:device.deviceId, ...receipt};
  // 先持久化领取事实。进程意外退出后只核对结果，永远不按残留记录再次启动模型。
  await save(pendingFile, pending);
  const cancel = new AbortController();
  const done = new AbortController();
  const monitor = AbortSignal.any([done.signal,signal]);
  const abort = AbortSignal.any([cancel.signal,signal]);
  let state = "running";
  let rejection;
  async function watch() {
    let last = Date.now();
    while (!monitor.aborted) {
      await sleeping(2400, monitor);
      if (monitor.aborted) break;
      try {
        const info = await post(device,{action:"check",...receipt}, monitor);
        state = info.state;
        if (state !== "running") { cancel.abort(); break; }
        last = Date.now();
      } catch (error) {
        if (monitor.aborted) break;
        if (error.safe || Date.now() - last > 16000) {
          if (error.safe) rejection = error;
          cancel.abort();
          break;
        }
      }
    }
  }
  const watching = watch();
  console.log("正在运行", adapters[task.provider].title);
  let result;
  try {
    result = await executeText(task, device.settings, abort);
  } catch {
    result = {failure:"failed"};
  } finally {
    done.abort();
    await watching;
  }
  if (rejection) throw rejection;
  if (state === "closed") {
    await rm(join(root, pendingFile), {force:true});
    return;
  }
  if (state === "stop") result = {failure:"canceled"};
  else if (abort.aborted) result = {failure:"interrupted"};
  await save(pendingFile,{ ...pending, result });
}

// 独立脚本和桌面主进程使用同一领取、撤销与恢复流程。凭据、路径和进程均留在本机。
export async function runConnector(device, signal, notify = () => {}) {
  await privateDirectory();
  let lastCheck = 0, checkedFor, failures = 0, connected = false, proposed = false;
  while (!signal.aborted) {
    try {
      const pending = await load(pendingFile);
      if (pending) {
        if (pending.deviceId !== device.deviceId) throw fail("存在其他设备的未确认任务，请先核对绑定。");
        const {requestId,receipt,result} = pending;
        const response = await post(device, {action:"finish",requestId,receipt,...(result || {failure:"interrupted"})}, signal);
        if (response.state !== "closed") throw closed();
        await rm(join(root, pendingFile),{force:true});
        console.log("本轮已结束，可在 Pip 查看结果。");
        if (signal.aborted) break;
        if (result?.failure === "unavailable" || result?.failure === "unauthorized") lastCheck = 0;
      }
      const action = connected && Date.now() - lastCheck < 300000 ? "poll" : "heartbeat";
      const info = await post(device, {action}, signal);
      if (info.state === "proposed" && /^\d{6}$/.test(info.verification)) {
        if (!proposed) console.log("等待网页确认配对 · 核对码",info.verification);
        if (!proposed) notify({type:"verification",verification:info.verification});
        proposed = true;
      } else if (info.state === "paired") {
        if (!connected) console.log("已连接",device.name,"· 按 Ctrl+C 暂停，运行 start 可恢复。");
        if (!connected) notify({type:"connected",deviceId:info.deviceId});
        connected = true;
        if (info.task && action === "poll") {
          notify({type:"running"});
          try { await perform(device, info.task, signal); }
          finally { notify({type:"idle"}); }
          continue;
        }
        if (!lastCheck || checkedFor !== info.refreshAt || Date.now() - lastCheck >= 300000) {
          const report = await detectAgents(device.settings,true);
          if (signal.aborted) break;
          const agents = report.map(({provider,version,status}) => ({provider,version,status}));
          const acknowledged = await post(device, {action:"heartbeat", agents, refreshAt:info.refreshAt ?? 0},signal);
          if (acknowledged.state !== "paired") throw closed();
          checkedFor = info.refreshAt;
          lastCheck = Date.now();
          for (const agent of agents) show(agent);
        }
      } else throw closed();
      failures = 0;
      await sleeping(proposed && !connected ? 1300 : 2500, signal);
    } catch (error) {
      if (signal.aborted) break;
      if (error.safe || error.code || error instanceof SyntaxError) throw error;
      if (failures === 0) console.log("连接中断，正在重连。已领取的任务不会重复执行。");
      if (connected) notify({type:"offline"});
      connected = false;
      lastCheck = 0;
      await sleeping(Math.min(30000,1500 * 2 ** failures++),signal);
    }
  }
}

async function lock() {
  const path = join(root,"running.lock");
  const pid = await load("running.lock");
  if (pid !== null) {
    try {
      if (!Number.isSafeInteger(pid) || pid <= 0) throw fail("本机锁记录异常。");
      process.kill(pid,0);
      throw fail("已有连接器在运行，请先在原终端按 Ctrl+C 暂停。");
    } catch (error) {
      if (error.code !== "ESRCH") throw error;
      await rm(path);
    }
  }
  const file = await open(path,"wx",0o600);
  try { await file.writeFile(String(process.pid)); }
  finally { await file.close(); }
  return async () => {
    if (await load("running.lock") === process.pid) await rm(path,{force:true});
  };
}

// 桌面主进程独占的本机授权接口。网页只触发配对/恢复请求，不接收探测结果、路径、进程句柄或设备凭据。
export async function runDesktop(request, approve, notify, signal) {
  const { mode, code, deviceId, workspaceId } = request;
  const endpoint = validateEndpoint(request.endpoint);
  if (!["pair","resume","setup"].includes(mode) || !/^[1-9]\d{0,18}$/.test(deviceId) ||
      !/^[1-9]\d{0,18}$/.test(workspaceId) || (mode === "pair" && !/^[A-F0-9]{24}$/.test(code))) throw closed();
  await privateDirectory();
  const release = await lock();
  try {
    let device = await load(deviceFile);
    if (mode !== "pair" && (!device || device.endpoint !== endpoint || device.workspaceId !== workspaceId ||
        device.deviceId !== deviceId)) throw fail("本机没有这条绑定。请在原电脑上启动，或在本机重新配对。");
    if (mode !== "resume") {
      const found = await reviewAgents(device?.settings);
      if (signal.aborted) return;
      const choices = found.map(item => {
        const old = device?.settings[item.provider];
        const compatible = Boolean(item.identity && ["ready","unauthorized","unverified"].includes(item.status));
        const prior = mode === "setup" && compatible && Boolean(old?.enabled);
        const changed = prior && (old.path !== item.path || old.identity !== item.identity);
        return {
          provider:item.provider, title:adapters[item.provider].title,
          status:states[item.status] + (changed ? " · 程序已变更，请重新勾选" : ""),
          path:item.path || "", version:item.version, compatible, enabled:prior && !changed,
        };
      });
      const pending = mode === "pair" && Boolean(await load(pendingFile));
      const decision = await approve({type:"choose",choices,replacing:Boolean(device && mode === "pair"),pending});
      const enabled = decision?.enabled;
      if (!Array.isArray(enabled) || signal.aborted) return;
      const settings = {};
      for (const choice of choices) {
        const id = choice.provider;
        const match = found.find(item => item.provider === id);
        settings[id] = choice.compatible && enabled.includes(id)
          ? {enabled:true,path:match.path,identity:match.identity} : {enabled:false};
      }
      if (mode === "pair") device = await register(endpoint, "我的 Mac",settings,code,signal,request,decision.archive === true);
      else { device.settings = settings; await save(deviceFile,device); }
    }
    await runConnector(device,signal,notify);
  } finally {
    await release();
  }
}

// 私有匿名管道仅与父进程通信，父进程退出时终止子进程。敏感数据不放到命令行或 URL。
async function desktop(signal, stop) {
  const io = createInterface({input:process.stdin,terminal:false});
  const lines = io[Symbol.asyncIterator]();
  io.on("close",stop);
  const read = async () => {
    const line = await lines.next();
    if (line.done || line.value.length > 4096) throw closed();
    return JSON.parse(line.value);
  };
  const notify = data => process.stdout.write(JSON.stringify(data)+"\n");
  const choose = async event => {
    notify(event);
    return read();
  };
  // 运行日志留给终端模式；桌面管道只传定义好的事件。
  console.log = () => {};
  signal.addEventListener("abort", () => io.close(), {once:true});
  try {
    await runDesktop(await read(),choose,notify,signal);
  } catch (error) {
    if (!signal.aborted) notify({type:"error",message:safeMessage(error)});
  } finally {
    io.close();
  }
}

async function main() {
  const [, ,action,url] = process.argv;
  if (action === "desktop") {
    if (Number(process.versions.node.split(".")[0]) < 22) throw fail("需要 Node.js 22+");
    const controller = new AbortController();
    const stop = () => controller.abort();
    process.once("SIGINT",stop);
    process.once("SIGTERM",stop);
    await desktop(controller.signal,stop);
    return;
  }
  if (!["pair","setup","detect","start"].includes(action) || (action === "pair" && !url)) {
    console.log("Pip 连接器 · Node.js 22+\n" +
      "  node pip-connector.mjs pair <网页给出的地址>    首次配对并启动\n" +
      "  node pip-connector.mjs start                    恢复连接\n" +
      "  node pip-connector.mjs setup                    更改授权与路径并启动\n" +
      "  node pip-connector.mjs detect                   只在本机查看程序版本");
    return;
  }
  if (Number(process.versions.node.split(".")[0]) < 22) throw fail("请先安装 Node.js 22 或更高版本。");
  if (action === "detect") {
    for (const agent of await detectAgents()) show(agent);
    return;
  }
  const endpoint = action === "pair" ? validateEndpoint(url) : null;
  await privateDirectory();
  const release = await lock();
  const controller = new AbortController();
  const {signal} = controller;
  const stop = () => controller.abort();
  process.once("SIGINT",stop);
  process.once("SIGTERM",stop);
  try {
    let device = await load(deviceFile);
    if (!device && !endpoint) throw fail("还没有配对，请打开 Pip 的「选择助手」并运行配对命令。");
    if (action !== "start") {
      const input = createInterface({input:process.stdin,output:process.stdout});
      input.on("SIGINT",stop);
      const ask = async prompt => (await input.question(prompt,{signal})).trim();
      try {
        if (endpoint) device = await enroll(endpoint,ask,signal,device);
        else {
          device.settings = await configure(ask,device.settings);
          await save(deviceFile,device);
        }
      } finally { input.close(); }
    }
    await runConnector(device,signal);
  } catch (error) {
    if (!signal.aborted) throw error;
  } finally {
    process.off("SIGINT",stop);
    process.off("SIGTERM",stop);
    await release();
  }
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main().catch(error => { console.error(safeMessage(error)); process.exitCode = 1; });
}
