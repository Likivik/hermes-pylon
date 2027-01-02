# Hot-preview loop

`tools/ui-loop.sh` boots a headless emulator, runs `:app:hotRun`, and captures
the Compose UI without Android Studio.

```bash
nix develop --offline -c ./tools/ui-loop.sh up
nix develop --offline -c ./tools/ui-loop.sh snap chat
nix develop --offline -c ./tools/ui-loop.sh status
nix develop --offline -c ./tools/ui-loop.sh down
```

## Persistent AVD

The loop uses one AVD, `pylon-hot`, under `.hermes/avd/`. Its data partition is
6G. A `.pylon-data-6g` marker beside the AVD records that the one-time resize
was done, so installed apps and app data survive later `down`/`up` cycles. The
first resize deletes the old userdata image; `up` reinstalls the app and
recreates its data. Uninstalling the package removes that app's data as usual.

## Quickboot snapshot

A graceful `down` asks the emulator to exit with `adb emu kill`, lets the guest
serialize the `default_boot` snapshot, and waits up to 90 s for the process to
exit. Only after a successful exit does the loop refresh the snapshot
fingerprint. If the emulator does not exit in time, the loop kills it and keeps
the previous snapshot and fingerprint.

The snapshot fingerprint covers the emulator version, system image, memory
size, and GPU mode. `up` reuses `default_boot` only when all of them match. On a
missing or mismatched snapshot it boots cold. A snapshot that fails to restore
or does not boot within 120 s is killed and retried once with a cold boot; the
cold boot gets the full boot timeout. A successful snapshot boot settles for
5 s; a cold boot settles for 20 s.

The loop stores only `default_boot`: no snapshot history and no automatic data
or snapshot pruning. `reset` is the escape hatch that deletes the AVD, its data,
and its snapshot; the next `up` starts fresh.

## GPU

The default is `UI_LOOP_GPU=swangle` (ANGLE software renderer). `UI_LOOP_GPU=host`
is accepted but cannot boot in this headless loop: it finds the NVIDIA GTX 1660
as a Vulkan device, then fails with `Failed to get EGL display` and `Failed to
initialize GL emulation` because no X display is present. Other values are
rejected. Xvfb is not accepted as proof of host GPU rendering. The GPU mode is
part of the snapshot fingerprint, so switching modes forces a cold boot (and a
new snapshot on the next successful `down`).

Cold boot under `swangle` takes about 47 s; boot from a snapshot takes about
26 s. Emulator CPU at idle is about 8%.
`down` can take several seconds longer than before because it waits for the
snapshot write.

To bypass the snapshot for one run:

```bash
UI_LOOP_COLD_BOOT=1 nix develop --offline -c ./tools/ui-loop.sh up
```

A cold boot started this way still saves a snapshot on a graceful `down`.

`reset` stops the emulator and hot session, then removes the AVD and its data.
The next `up` recreates and reinstalls everything.

## Status

`status` prints ADB state, `boot_completed`, the last screenshot, and whether
the hot session or its Gradle registry is active. `snap` reloads the app,
settles, and writes `.hermes/shots/<utc-timestamp>[-name].png`.

## Screen and theme selection

The preview hosts the real Sessions screen by default. Launch extras select
what to show:

```bash
adb shell am start -n io.github.likivik.pylon/.preview.PreviewActivity -e screen chat
adb shell am start -n io.github.likivik.pylon/.preview.PreviewActivity -e screen sessions
```

Both screens read the same sanitized snapshot (`FixtureChatApi` for chat,
`FixtureSessions` for the list), so opening a session from the list shows the
same rows the chat preview serves. Live statuses are fixture-static: the newest
session is working, the next is waiting. Theme and font extras (`theme`,
`font`) work as before. Start the activity with its full class name:
`io.github.likivik.pylon/com.m57.hermescontrol.preview.PreviewActivity`.

## Reload limits

Android hot reload uses JVM `RedefineClasses`: it can edit method bodies but
**cannot add new classes**. After pulling a new base, adding a screen, or
introducing any new class, `:app:reload` fails with "Adding new classes is not
supported" — run `down` + `up` to rebuild and reinstall instead. Keep `up`
detached (`setsid nohup ./tools/ui-loop.sh up &`): the script's cleanup trap
stops the emulator when its process dies. If a freshly installed build still
renders the old UI, run `adb shell pm clear io.github.likivik.pylon`: stale
per-app state survives reinstalls and force-stops and shadows new code.
