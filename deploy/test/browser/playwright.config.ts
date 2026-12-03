import { defineConfig } from "@playwright/test";

// Optional: runs against a live seeded pod. Nothing here runs on push.
export default defineConfig({
  testDir: ".",
  timeout: 60_000,
  retries: 0,
  use: {
    baseURL: process.env.PYLON_URL ?? "http://127.0.0.1:19119",
    // Use the browser already on the host instead of `playwright install` downloading
    // one. CI leaves this unset and keeps Playwright's own resolution.
    ...(process.env.PYLON_CHROMIUM
      ? { launchOptions: { executablePath: process.env.PYLON_CHROMIUM } }
      : {}),
  },
});
