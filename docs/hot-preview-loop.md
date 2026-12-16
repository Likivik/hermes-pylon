# Hot preview loop

A headless emulator plus Compose Hot Reload turns a Compose edit into a phone-size PNG:

```bash
nix develop --offline -c ./tools/ui-loop.sh up          # terminal 1: boot AVD and start the hot session
nix develop --offline -c ./tools/ui-loop.sh snap chat   # terminal 2: reload and capture
nix develop --offline -c ./tools/ui-loop.sh status
nix develop --offline -c ./tools/ui-loop.sh down
```

`up` boots or reuses the `pylon-hot` AVD and keeps the Compose Hot Reload session in the foreground.
First boot is slow. `snap` grants `POST_NOTIFICATIONS`, runs `:app:reload`, waits for the frame, saves
`.hermes/shots/<utc>[-name].png`, and prints the path; when two captures hash the same it also prints
`unchanged`. Always open the PNG and check the pixels.

## How it is wired

- `app/src/composeHotReload` contains `PreviewHost`, the preview activity rendering the real
  `ChatScreen` over fixture data.
- `app/src/chatFixtures` holds the fake chat data layer used by the preview. Both source sets are
  excluded from the debug APK.
- The preview passes `FakeChatTransport` and marks the connection `CONNECTED` after the session
  switch, so the chat renders instead of the loading overlay.
- Gradle uses `-Ppylon.hotReload=true`, which selects the Android Compose Hot Reload plugin and the
  preview launcher. The hot session uses `.gradle-home-hot` so it never contends with
  `tools/build.sh` and its lock.
- Structural changes (new modules, dependencies, manifest, generated resources) need `down` then
  `up`; ordinary Compose edits use `snap`.

State lives in gitignored `.hermes/avd`, `.hermes/shots`, and `.gradle-home-hot`.
