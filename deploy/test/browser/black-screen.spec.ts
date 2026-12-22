import { expect, type Page, test } from "@playwright/test";

/**
 * Boot check on a phone-sized viewport: the app must reach its first frame without a crash.
 *
 * Shipped bug: on mobile web the app died with
 * `kotlin.IllegalArgumentException: updateRootConstraints called while measuring` (or a
 * dereferencing-null-pointer failure right after), leaving a black screen with the boot overlay
 * gone. The viewport meta also lacked `viewport-fit=cover`, so the browser chrome resized the
 * layout under Compose mid-measure. `tools/dev-server/test_serve.py` guards the meta tag; this
 * test guards the visible outcome: no fatal console error and a live `window.__pylon` bridge.
 *
 * Needs a signed-in server: the pod's preview (`:18080`) with `PYLON_PASSWORD`.
 */

const URL = process.env.PYLON_APP_URL ?? "http://127.0.0.1:18080";
const PASSWORD = process.env.PYLON_PASSWORD ?? "";

const FATAL = /updateRootConstraints|dereferencing null pointer/i;

test.use({ viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true });

test.skip(!PASSWORD, "PYLON_PASSWORD is not set: the app does not boot before sign-in");

async function signIn(page: Page) {
  await page.goto(URL);
  await page.getByLabel(/username/i).fill("seed");
  await page.getByLabel(/password/i).fill(PASSWORD);
  await page.getByRole("button", { name: /sign in/i }).click();
  await page.waitForFunction(() => !!(window as any).__pylon, null, { timeout: 90_000 });
}

test("a phone-sized boot reaches the app without a measure crash", async ({ page }) => {
  const errors: string[] = [];
  page.on("console", (msg) => {
    if (msg.type() === "error") errors.push(`console.error: ${msg.text()}`);
  });
  page.on("pageerror", (err) => {
    errors.push(`pageerror: ${err.message}`);
  });
  await page.addInitScript(() => {
    (window as any).__pylonUnhandled = [];
    window.addEventListener("unhandledrejection", (event) => {
      const reason = (event as PromiseRejectionEvent).reason;
      (window as any).__pylonUnhandled.push(
        reason && reason.message ? String(reason.message) : String(reason),
      );
    });
  });

  await signIn(page);

  const unhandled = await page.evaluate(
    () => ((window as any).__pylonUnhandled as string[]) ?? [],
  );
  const all = [...errors, ...unhandled.map((r) => `unhandledrejection: ${r}`)];
  const fatal = all.filter((line) => FATAL.test(line));
  expect(fatal, `fatal boot errors:\n${fatal.join("\n")}`).toEqual([]);
  expect(await page.evaluate(() => !!(window as any).__pylon)).toBe(true);
  // Non-fatal console noise is kept in the report but does not fail the boot check.
  test.info().annotations.push({ type: "console-errors", description: all.join("\n") || "none" });
});
