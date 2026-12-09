// Requires the local static preview server and Chrome; no backend or external APIs.
const { test } = require("node:test");
const assert = require("node:assert/strict");
const { spawn } = require("node:child_process");
const fs = require("node:fs");
const path = require("node:path");
const os = require("node:os");

test("browser demo navigation, filters, creation and details without API calls", { timeout: 45000 }, async () => {
  const chrome = process.env.CHROME_PATH || "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe";
  const profile = fs.mkdtempSync(path.join(os.tmpdir(), "g5-discharge-browser-"));
  const processChrome = spawn(chrome, ["--headless=new", "--disable-gpu", "--no-first-run", "--remote-debugging-port=0", `--user-data-dir=${profile}`, "about:blank"], { stdio: "ignore" });
  let socket;
  try {
    const portFile = path.join(profile, "DevToolsActivePort");
    for (let i = 0; i < 120 && !fs.existsSync(portFile); i++) await new Promise(resolve => setTimeout(resolve, 100));
    assert.ok(fs.existsSync(portFile), "Chrome did not start");
    const port = fs.readFileSync(portFile, "utf8").split("\n")[0];
    const tabs = await fetch(`http://127.0.0.1:${port}/json/list`).then(response => response.json());
    const page = tabs.find(tab => tab.type === "page" && tab.url === "about:blank");
    assert.ok(page, "Chrome page target missing");
    socket = new WebSocket(page.webSocketDebuggerUrl);
    await new Promise((resolve, reject) => { socket.onopen = resolve; socket.onerror = reject; });
    const pending = new Map(), network = []; let counter = 0;
    socket.onmessage = event => {
      const message = JSON.parse(event.data);
      if (message.method === "Network.requestWillBeSent") network.push(message.params.request.url);
      if (message.id && pending.has(message.id)) { const { resolve, reject } = pending.get(message.id); pending.delete(message.id); message.error ? reject(new Error(message.error.message)) : resolve(message.result); }
    };
    const send = (method, params = {}) => new Promise((resolve, reject) => { const id = ++counter; pending.set(id, { resolve, reject }); socket.send(JSON.stringify({ id, method, params })); });
    const evaluate = async expression => { const result = await send("Runtime.evaluate", { expression, returnByValue: true, awaitPromise: true }); if (result.exceptionDetails) throw new Error(result.exceptionDetails.text); return result.result.value; };
    await send("Page.enable"); await send("Runtime.enable"); await send("Network.enable");
    await send("Emulation.setDeviceMetricsOverride", { width: 1920, height: 1080, deviceScaleFactor: 1, mobile: false });
    await send("Page.navigate", { url: "http://127.0.0.1:4173/?dischargeMode=mock" });
    for (let i = 0; i < 100 && !(await evaluate("!!document.querySelector('.d-table tbody tr')")); i++) await new Promise(resolve => setTimeout(resolve, 100));
    assert.equal(await evaluate("document.querySelectorAll('.d-table tbody tr').length"), 4,
      `url=${await evaluate("location.href")} body=${(await evaluate("document.body && document.body.innerText"))?.slice(0, 400)} network=${network.join(",")}`);
    assert.match(await evaluate("document.querySelector('.d-nav .active').textContent"), /Sorties hospitalières/);
    assert.equal(await evaluate("document.querySelectorAll('.d-stat').length"), 4);
    await evaluate("document.querySelector('[data-filter=blocked]').click()");
    assert.equal(await evaluate("document.querySelectorAll('.d-table tbody tr').length"), 1);
    await evaluate("document.querySelector('[data-action=create]').click()");
    assert.equal(await evaluate("document.querySelector('[role=dialog] h2').textContent"), "Préparer une sortie");
    await evaluate("document.querySelector('#d-encounter').value='ENC-001';document.querySelector('[data-action=submit-create]').click()");
    for (let i = 0; i < 100 && !(await evaluate("!!document.querySelector('.d-steps')")); i++) await new Promise(resolve => setTimeout(resolve, 100));
    assert.equal(await evaluate("document.querySelectorAll('.d-step').length"), 4);
    assert.equal(await evaluate("[...document.querySelectorAll('button')].find(x=>x.textContent.includes('Valider la sortie médicale')).disabled"), true);
    assert.match(await evaluate("document.querySelector('.d-summary').textContent"), /TEST-INS-001/);
    await evaluate("document.querySelector('[data-action=list]').click()");
    for (let i = 0; i < 100 && !(await evaluate("!!document.querySelector('.d-table tbody tr')")); i++) await new Promise(resolve => setTimeout(resolve, 100));
    await evaluate("document.querySelector('[data-filter=all]').click(); document.querySelector('[data-action=create]').click(); document.querySelector('#d-encounter').value='ENC-001'; document.querySelector('[data-action=submit-create]').click()");
    for (let i = 0; i < 100 && !(await evaluate("document.querySelector('.d-error')?.textContent.length > 0")); i++) await new Promise(resolve => setTimeout(resolve, 100));
    assert.match(await evaluate("document.querySelector('.d-error').textContent"), /existe déjà/);
    assert.equal(network.some(url => /\/api\//.test(url)), false);
  } finally {
    if (socket) socket.close();
    processChrome.kill();
  }
});
