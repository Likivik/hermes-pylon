import { spawn, type ChildProcess } from "node:child_process";
import * as fs from "node:fs";
import * as http from "node:http";
import * as net from "node:net";
import * as os from "node:os";
import * as path from "node:path";
import { expect, test } from "@playwright/test";

/**
 * The dev server's guard, proved in a browser.
 *
 * This is the failure that cost two evenings: the wasm bundle served by a bare static server answers
 * `/api`, `/auth`, `/ws` and `/webhook` with `index.html`, so the app sits in "Reconnecting…" and looks
 * broken. `index.html` carries a `<!--pylon-dev-server-->` token that `tools/dev-server/serve.py`
 * swaps for a marker; without the marker the page probes `/api/status` and takes over when the answer
 * is HTML.
 *
 * Both halves are proved here, against the real shell and the real server: a plain static server must
 * be refused, and serve.py must not be. No gateway is needed — the stub answers the one route the
 * guard looks at.
 */

const REPO = path.resolve(__dirname, "../../..");
const SHELL = path.join(REPO, "ui/src/wasmJsMain/resources/index.html");
const SERVE = path.join(REPO, "tools/dev-server/serve.py");
const GUARD_TEXT = /served by a plain static server/i;

let dist: string;

function freePort(): Promise<number> {
  return new Promise((resolve, reject) => {
    const probe = net.createServer();
    probe.once("error", reject);
    probe.listen(0, "127.0.0.1", () => {
      const port = (probe.address() as net.AddressInfo).port;
      probe.close(() => resolve(port));
    });
  });
}

async function waitFor(port: number, timeoutMs = 15_000): Promise<void> {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const open = await new Promise<boolean>((resolve) => {
      const socket = net.connect(port, "127.0.0.1");
      socket.once("connect", () => {
        socket.destroy();
        resolve(true);
      });
      socket.once("error", () => resolve(false));
    });
    if (open) return;
    await new Promise((r) => setTimeout(r, 100));
  }
  throw new Error(`nothing listening on ${port}`);
}

/** A bundle as the build leaves it: the real shell, token intact, plus the files it references. */
function makeDist(): string {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "pylon-guard-"));
  fs.copyFileSync(SHELL, path.join(dir, "index.html"));
  // The guard runs before the app; this stub only keeps the network log quiet.
  fs.writeFileSync(path.join(dir, "ui.js"), "console.log('stub');");
  return dir;
}

test.beforeAll(() => {
  dist = makeDist();
});

test.afterAll(() => {
  fs.rmSync(dist, { recursive: true, force: true });
});

test("a plain static server is refused, and says why", async ({ page }) => {
  const port = await freePort();
  // Exactly what `python3 -m http.server` does: every path that is not a file is an HTML error page.
  const server = http.createServer((req, res) => {
    const name = (req.url ?? "/").split("?")[0].replace(/^\//, "") || "index.html";
    const file = path.join(dist, name);
    if (fs.existsSync(file) && fs.statSync(file).isFile()) {
      res.writeHead(200, { "Content-Type": "text/javascript" });
      res.end(fs.readFileSync(file));
      return;
    }
    res.writeHead(404, { "Content-Type": "text/html; charset=utf-8" });
    res.end("<!doctype html><title>Error</title><p>File not found");
  });
  await new Promise<void>((resolve) => server.listen(port, "127.0.0.1", resolve));

  try {
    await page.goto(`http://127.0.0.1:${port}/`);
    await expect(page.getByText(GUARD_TEXT)).toBeVisible();
    await expect(page.getByText(/tools\/dev-server\/serve\.py/)).toBeVisible();
  } finally {
    server.close();
  }
});

test("the dev server is accepted", async ({ page }) => {
  const gatewayPort = await freePort();
  const gateway = http.createServer((req, res) => {
    res.writeHead(200, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ ok: true, path: req.url }));
  });
  await new Promise<void>((resolve) => gateway.listen(gatewayPort, "127.0.0.1", resolve));

  const port = await freePort();
  let server: ChildProcess | undefined;
  try {
    server = spawn(
      "python3",
      [SERVE],
      {
        env: {
          ...process.env,
          DIST_ROOT: dist,
          PYLON_PROXY_TARGET: `http://127.0.0.1:${gatewayPort}`,
          PYLON_ALLOW_STALE_DIST: "1",
          PORT: String(port),
          BIND: "127.0.0.1",
        },
        stdio: "ignore",
      },
    );
    await waitFor(port);

    await page.goto(`http://127.0.0.1:${port}/`);
    // The marker is what the server substituted; the guard must have stepped aside.
    expect(await page.evaluate(() => (window as any).__PYLON_DEV_SERVER__)).toBe(1);
    await expect(page.getByText(GUARD_TEXT)).toHaveCount(0);
    // And the app's own entry point was reached, not the guard's notice.
    expect(await page.title()).toBe("Pylon");
  } finally {
    server?.kill();
    gateway.close();
  }
});
