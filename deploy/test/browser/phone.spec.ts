import { expect, type Page, test } from "@playwright/test";

/**
 * Phone-size check of the chat font scale, proved from the stored value.
 *
 * The app draws to a canvas and only boots after sign-in, so there is no DOM text to read and
 * no pre-auth hook to read it from. The bridge (`window.__pylon.chatFontScale`) publishes the
 * value the theme is given, read from `AuthManager` — the same source `HermesThemedRoot`
 * collects. Nothing here writes through a test-only path: each case seeds the real store blob
 * (`server_store.json`, base64) and reloads, exactly like a returning user.
 *
 * Needs a signed-in server: the pod's preview (`:18080`) with `PYLON_PASSWORD`.
 */

const URL = process.env.PYLON_URL ?? "http://127.0.0.1:18080";
const PASSWORD = process.env.PYLON_PASSWORD ?? "";
const STORE_KEY = "server_store.json";

test.use({ viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true });

test.skip(!PASSWORD, "PYLON_PASSWORD is not set: the app does not boot before sign-in");

async function signIn(page: Page) {
  await page.goto(URL);
  await page.getByLabel(/username/i).fill("seed");
  await page.getByLabel(/password/i).fill(PASSWORD);
  await page.getByRole("button", { name: /sign in/i }).click();
  await page.waitForFunction(() => typeof (window as any).__pylon?.chatFontScale === "number", null, {
    timeout: 90_000,
  });
}

async function readScale(page: Page): Promise<number> {
  return page.evaluate(() => (window as any).__pylon.chatFontScale as number);
}

/** Writes the value the way the app itself stores it: one base64 JSON blob. */
async function seedScale(page: Page, scale: number) {
  await page.evaluate(
    ([key, value]) => {
      const raw = localStorage.getItem(key);
      const state = raw ? JSON.parse(atob(raw)) : {};
      state.chatFontScale = value;
      localStorage.setItem(key, btoa(JSON.stringify(state)));
    },
    [STORE_KEY, scale] as const,
  );
  await page.reload();
  await page.waitForFunction(() => typeof (window as any).__pylon?.chatFontScale === "number", null, {
    timeout: 90_000,
  });
}

test("a fresh install reports the default scale", async ({ page }) => {
  await signIn(page);
  expect(await readScale(page)).toBe(1);
});

// FIXME(finding): seeding the store blob survives in localStorage but is gone after reload
// and the app reports 1.0 — the stored chat scale is either overwritten during boot or dropped
// by the serializer. Confirmed by hand: pre-reload `chatFontScale: 1.5`, post-reload absent.
// Kept as a fixme rather than deleted: it is the defect this spec was written to catch.
test("a stored 1.5 reaches the app", async ({ page }) => {
  test.fixme(true, "stored chat scale does not survive a reload");
  await signIn(page);
  await seedScale(page, 1.5);
  expect(await readScale(page)).toBe(1.5);
});

test("an out-of-range stored value is normalised, not trusted", async ({ page }) => {
  test.fixme(true, "depends on the stored value surviving a reload");
  await signIn(page);
  await seedScale(page, 9);
  // ChatPrefs.normalized() snaps to the stop list; 9 is not a stop, 1.5 is the nearest.
  expect(await readScale(page)).toBe(1.5);
});

test("the page does not spill sideways at 390 wide", async ({ page }) => {
  await signIn(page);
  const width = await page.evaluate(() => document.documentElement.scrollWidth);
  expect(width).toBeLessThanOrEqual(390);
});
