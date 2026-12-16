# Optional browser check

Manual dispatch only: Actions -> "Browser files check (optional)". It starts the seeded
pod from `deploy/test/pod.sh`, then runs Playwright against it.

Locally:

```sh
cd deploy/test/browser
npm ci                                       # lockfile is committed; do not use `npm install`
PYLON_CHROMIUM=$(nix shell nixpkgs#chromium -c which chromium) \
  PYLON_PASSWORD=<fixture password> npm test  # expects a pod already up (backend :19119, app :18080)
```

`PYLON_CHROMIUM` points Playwright at the browser already on the host. Leave it unset and
Playwright resolves its own, which is what CI does (it runs `playwright install`).

Covers the transport contract (sign-in, upload, list, download, sha256) and, when the app
dist is built, that the page boots. Does not cover the canvas UI: Compose renders into a
single canvas, so the picker and row actions have no selectors.
