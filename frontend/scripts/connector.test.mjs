// 运行 node --test scripts/connector.test.mjs，只会执行测试生成的模拟 CLI。
import { test, after, before } from "node:test";
import { spawn } from "node:child_process";
import { createInterface } from "node:readline";
import { once } from "node:events";
import { fileURLToPath } from "node:url";
import assert from "node:assert/strict";
import { mkdtemp, readFile, writeFile, rm, stat, symlink, readdir } from "node:fs/promises";
import { join } from "node:path";
import { tmpdir } from "node:os";
import { randomUUID } from "node:crypto";
import { setTimeout as delay } from "node:timers/promises";

const dir = await mkdtemp(join(tmpdir(),"pip-test-connector-"));
process.env.PIP_CONNECTOR_DIR = dir;
const { detectAgents, executeText, runConnector, runDesktop } = await import("../public/connector/pip-connector.mjs");
const settings = {};
const fakeCli = String.raw`#!/usr/bin/env node
const args = process.argv.slice(2);
if (args.includes("--version")) console.log("0.3.0-rc.3");
else if (args.includes("--help")) console.log("--safe-mode --disable-slash-commands --restricted --tools --strict-mcp-config --no-session-persistence dontAsk --ignore-user-config --ephemeral --ignore-rules --sandbox --approval-policy");
else if (args.includes("--dump-config")) {
  console.log("- id: headless-runner");
  console.log(require("node:fs").readFileSync(args[args.indexOf("--patch")+1],"utf8"));
} else if (args[0] === "features") {
  for (const flag of ["shell_tool","unified_exec","apps","plugins","hooks","computer_use","multi_agent","multi_agent_v2","view_image","image_generation","js_repl","memories"]) console.log(flag + " stable false");
} else if (args[0] === "auth") console.log('{"loggedIn":true,"email":"private"}');
else if (args[0] !== "login") {
  const text = require("node:fs").readFileSync(0,"utf8");
  if (args.includes(text) || process.env.PIP_CONNECTOR_DIR) process.exit(10);
  if (args.includes("exec") && (!args.includes("--ignore-user-config") || !args.includes("read-only"))) process.exit(11);
  if (args.includes("--print") && (!args.includes("--safe-mode") || !args.includes("--disable-slash-commands") || !args.includes("--restricted") || args[args.indexOf("--tools") + 1] !== "")) process.exit(12);
  if (args.includes("--profile") && (!args.includes("--patch") || !args.includes("never"))) process.exit(13);
  if (args.includes("--profile") && !require("node:fs").readFileSync(args[args.indexOf("--patch")+1],"utf8")
    .includes("- id: session-title-llm\n  disabled: true")) process.exit(14);
  console.error("private diagnostic");
  if (text === "wait") setTimeout(()=>{},10000);
  else if (text === "long") console.log("x".repeat(65000));
  else if (text === "spaces") console.log("  段落  \n");
  else console.log("答复 " + text);
}
`;
const skip = process.platform === "win32";
const task = (provider,prompt) => ({ requestId:randomUUID(),receipt:randomUUID(), provider,prompt,timeoutSeconds:10 });
before(async () => {
  if (skip) return;
  // 桌面内置 Node 的完整路径含空格，脚本由 env 在隔离的测试 PATH 中定位它。
  await symlink(process.execPath, join(dir,"node"));
  process.env.PATH = dir;
  const fake = join(dir,"fake.cjs");
  await writeFile(fake,fakeCli,{mode:0o700});
  for (const name of ["codex","claude","dsh"]) await symlink(fake,join(dir,name));
  process.env.DEEPSEEK_API_KEY = "test-local-only";
  for (const id of ["codex","claude","deepseek"]) settings[id] = {path:fake,enabled:true};
  const detected = await detectAgents(settings,true);
  for (const {provider,status,identity} of detected) {
    assert.equal(status,"ready",provider);
    settings[provider].identity = identity;
  }
});
after(async () => { await rm(dir,{recursive:true,force:true}); });

test("三个内核只接收标准输入，排除诊断、原始登录信息和无关环境变量",{skip},async () => {
  for (const id of Object.keys(settings)) {
    const item = task(id,"中文换行\n--help  $PATH `字面内容`");
    const result = await executeText(item,settings);
    assert.deepEqual(result,{text:"答复 " + item.prompt});
    assert.deepEqual(await executeText(task(id,"spaces"),settings),{text:"  段落  \n"});
  }
});

test("禁止未启用、路径已变、未知执行器和超限输入，超限输出不会被截断采用",{skip},async () => {
  const item = task("codex","消息");
  for (const altered of [{}, {codex:{...settings.codex, enabled:false}}, {codex:{...settings.codex, identity:"changed"}}]) {
    assert.deepEqual(await executeText(item,altered),{failure:"unavailable"});
  }
  assert.deepEqual(await executeText(task("unknown","hi"),settings),{failure:"unavailable"});
  assert.deepEqual(await executeText(task("codex","x".repeat(52001)),settings),{failure:"unavailable"});
  assert.deepEqual(await executeText(task("codex","long"),settings),{failure:"overflow"});
  const stop = new AbortController();
  const running = executeText(task("claude","wait"),settings,stop.signal);
  await delay(70);
  stop.abort();
  assert.deepEqual(await running,{failure:"canceled"});
});

const device = {deviceId:"1",workspaceId:"2",name:"测试电脑",endpoint:"https://studio.example/execution/device/client",
  token:"3".repeat(64),settings};
const pending = join(dir,"pending.json");

test("检查授权后领取，核对刷新版本，只上传已批准的状态摘要和最终文本",{skip,timeout:15000},async t => {
  const item = task("claude","输入描述");
  const controller = new AbortController();
  const actions = [];
  t.mock.method(globalThis,"fetch",async (url,opts) => {
    assert.equal(url,device.endpoint);
    assert.equal(opts.redirect,"manual");
    assert.equal(opts.headers["X-Pip-Device"],device.token);
    const body = JSON.parse(opts.body);
    actions.push(body.action);
    assert.ok(!opts.body.includes("private") && !opts.body.includes(dir));
    const info = {deviceId:"1",workspaceId:"2",refreshAt:656,state:"paired"};
    if (body.agents) {
      assert.equal(body.refreshAt,656);
      assert.equal(body.agents.length,3);
      for (const agent of body.agents) assert.deepEqual(Object.keys(agent).sort(),["provider","status","version"]);
    }
    if (body.action === "poll") info.task = item;
    if (body.action === "finish") {
      assert.equal(body.text,"答复 输入描述");
      assert.equal(body.receipt,item.receipt);
      assert.equal((await stat(pending)).mode & 0o077,0);
      info.state = "closed";
      controller.abort();
    }
    return Response.json({code:200,data:info});
  });
  await runConnector(device,controller.signal);
  assert.deepEqual(actions.slice(0,4),["heartbeat","heartbeat","poll","finish"]);
  await assert.rejects(readFile(pending),{code:"ENOENT"});
});

test("进程重启只补传回执，缺少结果时报告中断，不再启动模型",{skip,timeout:5000},async t => {
  const item = task("claude","wait");
  let actual;
  let controller;
  t.mock.method(globalThis,"fetch",async (_,opts) => {
    actual ??= JSON.parse(opts.body);
    controller.abort();
    return Response.json({code:200,data:{deviceId:"1",workspaceId:"2",state:"closed"}});
  });
  for (const result of [undefined,{text:"已保存的结果"}]) {
    actual = undefined;
    controller = new AbortController();
    await writeFile(pending,JSON.stringify({deviceId:"1",requestId:item.requestId,receipt:item.receipt,result}),{mode:0o600});
    await runConnector(device,controller.signal);
    assert.deepEqual(actual,{action:"finish",requestId:item.requestId,receipt:item.receipt,...(result || {failure:"interrupted"})});
    await assert.rejects(readFile(pending),{code:"ENOENT"});
  }
});

test("拒绝远端明文地址、错误站点路径和跨设备响应",async t => {
  const signal = new AbortController().signal;
  const request = t.mock.method(globalThis,"fetch",async () => Response.json({code:200,data:{deviceId:"3",workspaceId:"2",state:"paired"}}));
  for (const endpoint of ["http://example.org/execution/device/client","https://studio.example/other"]) {
    await assert.rejects(runConnector({...device,endpoint},signal),/无效/);
  }
  assert.equal(request.mock.calls.length,0);
  await assert.rejects(runConnector(device,signal),/失效/);
});

test("已移动或更新的程序须在管理授权时重新勾选，恢复和执行不自动更换程序",{skip},async t => {
  const file = join(dir,"device.json");
  const previous = structuredClone(device);
  previous.settings.claude.path = join(dir,"gone","claude");
  previous.settings.deepseek.identity = "changed";
  await writeFile(file,JSON.stringify(previous),{mode:0o600});
  t.after(() => rm(file,{force:true}));
  const status = await detectAgents(previous.settings,true);
  assert.equal(status.find(a => a.provider === "claude").status,"missing");
  assert.equal(status.find(a => a.provider === "deepseek").status,"unverified");
  assert.deepEqual(await executeText(task("claude","消息"),previous.settings),{failure:"unavailable"});
  let choices;
  await runDesktop({mode:"setup",deviceId:"1",workspaceId:"2",endpoint:device.endpoint}, async event => {
    choices = event.choices;
    return null; // 用户取消，不更新本机记录。
  },() => assert.fail("取消后不应连接平台"),new AbortController().signal);
  assert.equal(choices.find(a => a.provider === "codex").enabled,true);
  assert.equal(choices.find(a => a.provider === "claude").path,join(dir,"claude"));
  for (const id of ["claude","deepseek"]) {
    const item = choices.find(a => a.provider === id);
    assert.equal(item.compatible,true);
    assert.equal(item.enabled,false);
    assert.match(item.status,/重新勾选/);
  }
  assert.deepEqual(JSON.parse(await readFile(file,"utf8")),previous);
});

test("桌面管道核对身份、选定授权、恢复和换绑，不对网页暴露本机凭据",{skip,timeout:35000},async t => {
  const mockNetwork = join(dir,"offline.mjs");
  await writeFile(mockNetwork,`
    let proposed = false;
    globalThis.fetch = async (url,opts) => {
      const body = JSON.parse(opts.body);
      const data = { deviceId:"10", workspaceId:"20", state:"paired", refreshAt:0 };
      if (body.action === "join" || proposed) {
        data.state = "proposed";
        data.verification = "000012";
        proposed = !proposed;
      }
      return Response.json({code:200,data});
    };
  `);
  const workers = [];
  t.after(() => { for (const child of workers) if (child.exitCode == null) child.kill(); });
  function launch(request) {
    const file = fileURLToPath(new URL("../public/connector/pip-connector.mjs",import.meta.url));
    const child = spawn(process.execPath,["--import",mockNetwork,file,"desktop"],{
      stdio:"pipe",env:{HOME:dir,PATH:dir,PIP_CONNECTOR_DIR:dir,DEEPSEEK_API_KEY:"test-local-only"},
    });
    workers.push(child);
    const exited = once(child,"exit");
    const send = data => child.stdin.write(JSON.stringify(data)+"\n");
    const lines = createInterface({input:child.stdout})[Symbol.asyncIterator]();
    const read = async () => {
      const row = await lines.next();
      assert.equal(row.done,false);
      assert.ok(!row.value.includes("test-local-only") && !row.value.includes("private") && !row.value.includes("token"));
      return JSON.parse(row.value);
    };
    send(request);
    return {send,read,async close(){
      child.stdin.end();
      assert.deepEqual(await exited,[0,null]);
      await assert.rejects(readFile(join(dir,"running.lock")),{code:"ENOENT"});
    }};
  }
  const request = {mode:"pair",deviceId:"10",workspaceId:"20",endpoint:device.endpoint,code:"F".repeat(24)};
  const runner = launch(request);
  const view = await runner.read();
  assert.equal(view.type,"choose");
  assert.ok(view.choices.every(c => !c.enabled && c.compatible));
  runner.send({enabled:["claude"]});
  assert.deepEqual(await runner.read(),{type:"verification",verification:"000012"});
  assert.deepEqual(await runner.read(),{type:"connected",deviceId:"10"});
  await runner.close();
  const stored = JSON.parse(await readFile(join(dir,"device.json"),"utf8"));
  assert.ok(stored.settings.claude.enabled && !stored.settings.codex.enabled && !stored.settings.deepseek.enabled);
  const wrong = launch({...request,mode:"resume",workspaceId:"21"});
  assert.equal((await wrong.read()).type,"error");
  await wrong.close();
  const resumed = launch({...request,mode:"resume"});
  assert.equal((await resumed.read()).type,"connected");
  await resumed.close();
  await writeFile(pending,JSON.stringify({deviceId:"10",result:{text:"未核实的结果"}}),{mode:0o600});
  const denied = launch(request);
  assert.equal((await denied.read()).pending,true);
  denied.send({enabled:[]});
  assert.equal((await denied.read()).type,"error");
  await denied.close();
  const renewed = launch(request);
  assert.equal((await renewed.read()).pending,true);
  renewed.send({enabled:["codex"],archive:true});
  assert.equal((await renewed.read()).type,"verification");
  await renewed.close();
  const archive = (await readdir(dir)).find(name => name.startsWith("archived-"));
  assert.match(await readFile(join(dir,archive),"utf8"),/未核实的结果/);
  await assert.rejects(readFile(pending),{code:"ENOENT"});
});
