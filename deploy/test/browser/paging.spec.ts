import { test, expect } from "@playwright/test";

/**
 * Room-gap repro: the transcript resume window hydrates the newest 150 messages
 * and must keep `hasOlder=true` when the session holds more. Reaching the top of
 * the list then has to fire `loadOlder` and land exactly the missing rows
 * (count - 150), after which `hasOlder` ends false.
 *
 * Before the fix `resumeHydrate` hardcoded `hasOlderMessages = false`, so the gap
 * was never paged: the Room showed 150 of its messages and the rest were
 * unreachable. This test fails on that build and pins the repaired behaviour.
 *
 * The assertions are arithmetic (landed == count - resumed) rather than frozen
 * numbers, because every probe message appended to the Room shifts the total;
 * the plan baseline (176 messages, 26-row gap) is asserted as a floor.
 */

const USER = process.env.PYLON_USER ?? "seed";
const PASSWORD = process.env.PYLON_PASSWORD;
const APP_URL = process.env.PYLON_APP_URL ?? "http://127.0.0.1:18080";
/** The seeded Room fixture; its row carries the avatar initial in its name. */
const ROOM_TITLE = process.env.PYLON_ROOM_TITLE ?? "Room schema baseline";

test.skip(!PASSWORD, "PYLON_PASSWORD is required");

/** Captures the app's CHATDIAG instrumentation before boot (resumeHydrate fires at open). */
const HOOK = `(() => {
  window.__diag = [];
  for (const m of ['log', 'warn', 'error', 'debug', 'info']) {
    const orig = console[m];
    console[m] = (...a) => {
      try {
        window.__diag.push(m + ': ' + a.map(x => { try { return String(x); } catch (e) { return '?'; } }).join(' '));
      } catch (e) {}
      orig(...a);
    };
  }
  window.addEventListener('error', e => window.__diag.push('ERR: ' + (e.message || e.error || '?')));
  window.addEventListener('unhandledrejection', e => window.__diag.push('REJ: ' + String(e.reason)));
})();`;

/** Signs in through the page's own cookie jar; the app shell only boots for a session. */
const signIn = async (page: import("@playwright/test").Page): Promise<void> => {
  const login = await page.request.post("/auth/password-login", {
    data: { provider: "basic", username: USER, password: PASSWORD },
  });
  expect(login.status(), "sign-in").toBe(200);
};

/** Last captured diag line containing `needle`, or null. */
const lastDiag = (page: import("@playwright/test").Page, needle: string): Promise<string | null> =>
  page.evaluate((n: string) => {
    const lines: string[] = (window as any).__diag ?? [];
    for (let i = lines.length - 1; i >= 0; i--) {
      if (lines[i].includes(n)) return lines[i];
    }
    return null;
  }, needle);

/** Dump for failure messages: the tail of the diag is enough to see where paging stopped. */
const diagTail = (page: import("@playwright/test").Page): Promise<string[]> =>
  page.evaluate(() => ((window as any).__diag ?? []).filter((s: string) => s.includes("CHATDIAG")).slice(-12));

/**
 * Opens the Room from the session rail. Compose exposes rows as buttons in the
 * accessibility tree; role locators pierce the shadow root. The wasm canvas
 * covers every node, so input is delivered as real pointer events at the
 * node's box (mouse click) with a keyboard Enter activation as fallback.
 */
const openRoom = async (page: import("@playwright/test").Page): Promise<void> => {
  const roomRow = page.getByRole("button", { name: /Room schema baseline/ }).first();
  await page.getByRole("button", { name: "Open navigation drawer" }).click({ force: true });
  await expect(roomRow).toBeVisible({ timeout: 10_000 });
  const opened = async (): Promise<boolean> => (await lastDiag(page, "CHATDIAG")) !== null;
  const roomBox = (await roomRow.boundingBox())!;
  // Compose draws into a wasm canvas, so a synthetic click may vanish. Each activation gets a
  // bounded poll on the transcript's own log line instead of a fixed sleep, and the next attempt
  // only starts if the previous one produced nothing.
  const attempts: Array<() => Promise<void>> = [
    async () => page.mouse.click(roomBox.x + roomBox.width / 2, roomBox.y + roomBox.height / 2),
    async () => {
      await roomRow.focus();
      await page.keyboard.press("Enter");
    },
    async () => roomRow.click({ force: true }),
  ];
  for (const activate of attempts) {
    await activate();
    try {
      await expect.poll(opened, { timeout: 6_000, intervals: [200, 400, 800] }).toBe(true);
      return;
    } catch {
      // try the next activation
    }
  }
  throw new Error(`Room did not open; diag=${JSON.stringify(await diagTail(page))}`);
};

test("Room resume keeps its gap and loadOlder lands it", async ({ page }) => {
  await page.addInitScript(HOOK);
  await signIn(page);
  await page.goto(`${APP_URL}/?profile=default`);
  await expect
    .poll(() => page.evaluate(() => (window as any).__hermesWsState?.status ?? "absent"), {
      timeout: 30_000,
      intervals: [500, 1000, 2000],
    })
    .toBe("CONNECTED");

  // Warm the cache on a cold open, then reload and re-open: the resume-hydrate
  // path (hydrateResumeMessages, the gap bug's code path) only runs when the WS
  // session.resume ack arrives with a warm local cache — ChatRouter.kt calls it
  // there and skips it on a cold cache.
  await openRoom(page);
  // The cold open warms the cache (logs reduceLoaded on the HistoryLoaded path); openRoom already
  // returned on a CHATDIAG line, which is the signal that the transcript load ran.
  await page.reload();
  await openRoom(page);

  // 1) resumeHydrate must report a real gap: 150 resumed of a larger count, hasOlder=true.
  await expect
    .poll(() => lastDiag(page, "CHATDIAG resumeHydrate"), {
      timeout: 30_000,
      intervals: [250, 500, 1000],
    })
    .toBeTruthy();
  const resume = (await lastDiag(page, "CHATDIAG resumeHydrate"))!;
  const r = /resumeHydrate session=\S+ resumed=(\d+) count=(\d+) hasOlder=(\w+)/.exec(resume);
  expect(r, `resumeHydrate line shape: ${resume}`).toBeTruthy();
  const resumed = Number(r![1]);
  const count = Number(r![2]);
  expect(resumed, "resume window").toBe(150);
  expect(count, "Room's message_count floor (plan: 176)").toBeGreaterThanOrEqual(176);
  expect(r![3], `hasOlder on resume: ${resume}`).toBe("true");

  // 2) Scrolling to the top must fire loadOlder and land exactly the gap rows.
  // Wheel over the message rows; fall back to a drag if the list ignores wheel.
  const row = page
    .getByRole("button", { name: /\d{1,2}:\d{2}\s?(AM|PM)/ })
    .first();
  await expect.poll(() => row.boundingBox(), { timeout: 10_000 }).toBeTruthy();
  const box = (await row.boundingBox())!;
  const cx = box.x + box.width / 2;
  const cy = box.y + Math.min(box.height / 2, 120);

  const landed = () => lastDiag(page, "CHATDIAG history.landed");
  for (let i = 0; i < 100; i++) {
    if (await landed()) break;
    await page.mouse.move(cx, cy);
    await page.mouse.wheel(0, -800);
    await page.waitForTimeout(120);
  }
  if (!(await landed())) {
    // Drag fallback: press inside the list and drag downwards to scroll up.
    for (let i = 0; i < 40; i++) {
      if (await landed()) break;
      await page.mouse.move(cx, cy);
      await page.mouse.down();
      await page.mouse.move(cx, cy + 400, { steps: 8 });
      await page.mouse.up();
      await page.waitForTimeout(150);
    }
  }

  const landedLine = await landed();
  expect(
    landedLine,
    `loadOlder must land the gap; diag=${JSON.stringify(await diagTail(page))}`,
  ).toBeTruthy();
  const l = /history\.landed session=\S+ added=(\d+) total=(\d+) returned=(\d+)/.exec(landedLine!);
  expect(l, `history.landed line shape: ${landedLine}`).toBeTruthy();
  const added = Number(l![1]);
  const total = Number(l![2]);
  expect(added, `landed rows must be the gap (${count} - ${resumed})`).toBe(count - resumed);
  expect(total, `transcript must end at the server count (${count})`).toBe(count);

  // 3) The screen state must settle at hasOlder=false.
  await expect
    .poll(() => lastDiag(page, "CHATDIAG effect"), { timeout: 10_000, intervals: [250, 500] })
    .toContain("hasOlder=false");
});
