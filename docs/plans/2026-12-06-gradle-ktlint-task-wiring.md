# ktlint and the generated BuildConfig: declare the producer, exclude the tree

Status: implemented in this PR.

## Goal

`ktlintCheck` and a compile in one Gradle invocation stop failing with an implicit-dependency
validation error, and the generated `BuildConfig.kt` stops being linted.

## What was actually wrong (the first diagnosis was incomplete)

Two separate faults, and only fixing both makes the error go away.

1. **The producer was not declared.** `ui/build.gradle.kts` registered the generated directory as a
   source root with `kotlin.srcDir(buildConfigOutDir)` — a `Provider<Directory>`. Gradle therefore saw
   files appearing in an input root with no task admitting it writes them, and failed with:

   ```
   Task ':ui:runKtlintCheckOverAndroidMainSourceSet' uses this output of task
   ':ui:generateUiBuildConfig' without declaring an explicit or implicit dependency.
   ```

   Declaring `dependsOn(generateBuildConfig)` on the lint tasks did **not** help: ordering is not the
   same as an input/output declaration, and the validation looks at the latter.

2. **The exclusion missed the tasks that needed it.** The block at the bottom of the file matched
   `it.name.startsWith("ktlint")`, but the tasks that read the Android source root are named
   `runKtlintCheckOverAndroidMainSourceSet` and `runKtlintFormatOver…`. They never matched, so
   machine-generated Kotlin was inside the gate.

## The fix

```kotlin
androidMain {
    // The task provider, not the directory: passing the producer is what registers builtBy, so every
    // consumer of this source root knows which task writes it.
    kotlin.srcDir(generateBuildConfig)
}
```

```kotlin
tasks.matching { it.name.contains("ktlint") }.configureEach {
    if (this is SourceTask) {
        exclude("**/build/generated/**")
    }
}
```

`srcDir(TaskProvider)` is the Gradle-blessed way to add a generated source root: it carries both the
outputs and the ownership, so compile and lint inherit the dependency without any task-by-task
`dependsOn`. `contains` fixes the second fault; `exclude` keeps generated files out of the style gate.

## How it was verified

- **RED:** `./tools/build.sh ktlintCheck :ui:jvmTest :ui:compileKotlinWasmJs :app:testDebugUnitTest
  --tests "*StoreDecodeTest*"` → `Property has implicit dependency … BUILD FAILED`. Note the four-task
  form: with only `ktlintCheck :ui:compileKotlinWasmJs` the graph validation does not trigger, which
  is why CI never saw this.
- **GREEN:** the same command → `BUILD SUCCESSFUL in 49s`.
- **The gate still bites:** appending `private val ktlintProbe =1` to
  `ui/src/commonMain/.../BuildFlags.kt` produced
  `BuildFlags.kt:24:26 Missing spacing after "="`, then the probe was reverted. An over-broad exclude
  would have swallowed it.
- **The graph is checked by CI now:** `./gradlew :ui:ktlintCheck :ui:compileKotlinWasmJs --dry-run`
  (a new step in `.github/workflows/android.yml`), verified locally as `BUILD SUCCESSFUL` with every
  task `SKIPPED`.

## Why CI never caught it

`android.yml` runs `./gradlew ktlintCheck` in one step and compiles in others. Gradle validates the
implicit dependency only when the producer and the consumer are in the same task graph. The new
`--dry-run` step puts them together for a few seconds without executing anything.

## Risks

- A directory-wide `exclude` can hide a hand-written file if one ever lands under `build/generated/`.
  That is the one thing the exclude is for; the probe above is the check that real sources still
  produce findings.
- `--dry-run` validates configuration, not execution. It catches missing dependencies and invalid
  task wiring — this exact class — not runtime failures.
- If a future ktlint plugin excludes `build/generated` on its own, both changes become dead code;
  a comment is enough, no need to pre-empt it.
