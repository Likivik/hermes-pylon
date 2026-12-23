import org.gradle.api.tasks.testing.Test
import java.time.Instant
import java.time.temporal.ChronoUnit

// `:ui` — Phase 1 of the Compose Multiplatform migration.
//
// Targets android + jvm + wasmJs (browser). Only `androidMain` carries real
// screens yet; `commonMain` is the slim shared sliver (`CmpProof`,
// `StringResolver`, the typed `Res` accessor) that every target compiles
// against. The desktop (`jvm`) and web (`wasmJs`) entry points are minimal
// proofs: `application { Window { ... } }` and `ComposeViewport { ... }`
// each render `CmpProof` plus a `stringResource(Res.string.…)` read, which
// is enough to exercise the Compose runtime and the Compose Resources
// pipeline end-to-end on each new toolchain without depending on the
// Android-only collaborators that live in `androidMain`. See
// `.hermes/plans/2026-10-15_135602-cmp-migration.md`.
//
// This module owns the Compose UI tree, the Room database, the OkHttp/WS
// network collaborators, encryption helpers,
// theme/data/util packages, and navigation. `:app` shrinks to a thin Android
// entry point (HermesControlApp + MainActivity + notification/).
//
// Namespace is `com.m57.hermescontrol` so the ~70 existing
// `import com.m57.hermescontrol.R` statements keep resolving unchanged.
// `:app` is reassigned to `com.m57.hermescontrol.app` so the two modules'
// generated R classes don't collide.
//
// Note on BuildConfig: `com.android.kotlin.multiplatform.library` does NOT
// support the standard AGP `buildConfig` / `buildConfigField` DSL — the
// `android {}` extension is intentionally not exposed for KMP modules (see
// AGP 9 migration guide). Three moved files (data/remote/ServerEndpointExtras.kt,
// data/remote/ApiClient.kt, util/AndroidLogSink.kt) plus two UI files
// (ui/system/SystemViewModel.kt, ui/settings/components/AboutSection.kt) need
// `BuildConfig.DEBUG` / `ALLOW_CLEARTEXT` / `VERSION_NAME` / `VERSION_CODE` /
// `GIT_SHA`. We replicate those constants here via a generated Kotlin file
// (`com.m57.hermescontrol.BuildConfig`) so the moved source compiles
// unchanged. The generation task re-runs whenever versionName / versionCode /
// gitSha change, and matches `:app`'s `buildConfigField` declarations exactly.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.compose.compiler)
    // Compose Multiplatform plugin (Phase 2). Pairs with compose-compiler above:
    // compose-compiler is the Kotlin-side compiler plugin, this one declares
    // the runtime artifact versions and configures Compose for every target.
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.room)
    alias(libs.plugins.ksp)
    alias(libs.plugins.ktlint)
}

// Build-time constants that need to flow into the generated BuildConfig.kt.
// Captured at configure time so the task input is stable for caching.
val versionNameVal: String =
    (project.findProperty("versionName") as? String) ?: "1.0-dev"
val versionCodeVal: Int =
    (project.findProperty("versionCode") as? String)?.toIntOrNull() ?: 1
val gitHeadFullVal: String =
    providers.exec {
        commandLine("git", "rev-parse", "HEAD")
    }.standardOutput.asText.get().trim()
val gitShaVal: String = gitHeadFullVal.take(7)
val sourceIsJj = rootProject.file(".jj").isDirectory
val sourceHeadVal: String =
    if (sourceIsJj) {
        providers.exec {
            commandLine("jj", "log", "-r", "@", "--no-graph", "-T", "commit_id")
        }.standardOutput.asText.get().trim()
    } else {
        gitHeadFullVal
    }
val sourceDirtyVal: Boolean =
    if (sourceIsJj) {
        false
    } else {
        providers.exec {
            commandLine("git", "status", "--porcelain")
        }.standardOutput.asText.get().isNotBlank()
    }
val sourceDigestVal: String =
    providers.exec {
        commandLine(
            "python3",
            rootProject.file("tools/dev-server/serve.py").absolutePath,
            "--source-digest",
            rootProject.projectDir.absolutePath,
        )
    }.standardOutput.asText.get().trim()

// `kspAndroid` is the per-target KSP configuration for the AGP-KMP library
// `android` target — `:app` (a single-platform Android module) uses `ksp(...)`
// in a flat `dependencies { }` block; here we must use `add(...)` because the
// KMP source-set layout doesn't expose a `ksp` configuration on the project.
dependencies {
    add("kspAndroid", libs.androidx.room.compiler)

    // The Compose BOM is applied to the `androidMain` configuration so every
    // androidx.compose.* resolved below it picks up the version constraints.
    // KMP libraries don't expose build-type-specific configurations (they
    // ship a single variant); Compose tooling stays in `:app` only.
    add("androidMainImplementation", platform(libs.androidx.compose.bom))
}

// Generate BuildConfig.kt so the moved code's `com.m57.hermescontrol.BuildConfig`
// references resolve. The output directory is wired into androidMain below.
//
// The KMP library plugin generates no BuildConfig, so this stands in for it.
// BLOCKING ISSUE (release builds): `:ui` is single-variant, so it cannot know
// whether the consuming `:app` build is debug or release. These two flags are
// therefore pinned to the DEBUG values, which is what the unit tests and dev
// builds exercise - but it means a RELEASE build now gets
// ALLOW_CLEARTEXT = true, where `:app`'s old per-build BuildConfig denied
// cleartext. That is a real security regression on the release path and must be
// fixed before any release build, by injecting these flags at runtime from
// `:app` (or routing them through `:shared`'s existing LogSink seam) instead of
// reading a library-level constant. See the CMP plan, Phase 1.
val buildConfigOutDir = layout.buildDirectory.dir("generated/source/buildConfig/androidMain")
val generateBuildConfig =
    tasks.register("generateUiBuildConfig") {
        group = "build"
        description = "Generates com.m57.hermescontrol.BuildConfig for the :ui KMP module."
        inputs.property("versionName", versionNameVal)
        inputs.property("versionCode", versionCodeVal)
        inputs.property("gitSha", gitShaVal)
        outputs.dir(buildConfigOutDir)
        // Configuration-cache safe: the action reads its inputs/outputs off the
        // task instead of capturing script-scope values (`buildConfigOutDir` is a
        // Provider, but the lambda also closed over `versionNameVal` and friends,
        // which Gradle reports as "Gradle script object references"). Reading
        // `inputs.properties` keeps the action free of build-script state.
        doLast {
            val generatedVersionName = inputs.properties.getValue("versionName") as String
            val generatedVersionCode = inputs.properties.getValue("versionCode") as Int
            val generatedGitSha = inputs.properties.getValue("gitSha") as String
            val pkgDir = outputs.files.singleFile.resolve("com/m57/hermescontrol")
            pkgDir.mkdirs()
            val lines =
                listOf(
                    "// Generated by ui/build.gradle.kts - do not edit.",
                    "package com.m57.hermescontrol",
                    "",
                    "/** Stand-in for the AGP-generated BuildConfig (KMP libraries get none). */",
                    "object BuildConfig {",
                    "    const val VERSION_NAME: String = \"$generatedVersionName\"",
                    "    const val VERSION_CODE: Int = $generatedVersionCode",
                    "    const val GIT_SHA: String = \"$generatedGitSha\"",
                    "    const val DEBUG: Boolean = true",
                    "    const val ALLOW_CLEARTEXT: Boolean = true",
                    "}",
                )
            pkgDir.resolve("BuildConfig.kt").writeText(lines.joinToString("\n", postfix = "\n"))
        }
    }

// The Room plugin refuses to configure a KSP target without a schema directory, even with
// `exportSchema = false`, so the folder stays declared and stays empty: nothing is exported while
// the database is pre-stable and has no migrations. See issue #298.
room {
    schemaDirectory("$projectDir/schemas")
}

kotlin {
    jvmToolchain(21)

    // Reuse the system node/yarn toolchain set up for `:shared` rather than
    // letting the Kotlin wasm plugin pull them from project-level Ivy repos
    // (which FAIL_ON_PROJECT_REPOS rejects). `rootProject.enableSystemToolchainForWasm()`
    // is invoked from `:shared/build.gradle.kts`; the callback fires once
    // the WasmNodeJsRootPlugin is applied to the root, which any module with a
    // `wasmJs` block triggers, so no second call is needed here.
    wasmJs {
        // Chrome warns "The WebAssembly exception handling 'try' instruction is
        // deprecated and should no longer be used" — emit `try_table` instead.
        compilerOptions {
            freeCompilerArgs.add("-Xwasm-use-new-exception-proposal")
        }
        browser {
            // `binaries.executable()` is the CMP plugin's switch for a
            // webpack-bundled Skiko runtime; without it
            // `checkComposeUiTestConfigurationForWasmJs` (CMP-4906)
            // refuses to wire up karma because the `runComposeUiTest`
            // tests in `commonTest` would have no Skiko to drive.
            // The `browser()` source-set is already chosen above, so the
            // produced bundle is what karma actually loads in Firefox.
            binaries.executable()
            testTask {
                useKarma {
                    // CI runners ship Chrome; the dev boxes here do not, so
                    // the browser is switchable: -PwasmTestBrowser=firefox.
                    if (providers.gradleProperty("wasmTestBrowser").orNull == "firefox") {
                        useFirefoxHeadless()
                    } else {
                        useChromeHeadless()
                    }
                }
            }
        }
    }

    jvm()

    android {
        namespace = "com.m57.hermescontrol"
        compileSdk {
            version = release(37) { minorApiLevel = 1 }
        }
        minSdk = 26

        // Opt in to Android resource processing — disabled by default in the
        // KMP library plugin (see CMP-9547 / AGP 9 migration guide). Without
        // this the `res/` folder is ignored and `R.string.*` / `R.drawable.*`
        // references fail to resolve silently.
        androidResources {
            enable = true
        }
    }

    sourceSets {
        // Intermediate source set for code that is byte-identical on the JVM
        // console target and the Android target. Both `jvmMain` and
        // `androidMain` depend on it, so one copy of the file serves both.
        // `wasmJsMain` deliberately does NOT: the web target needs its own
        // actual (no `java.*` on the web, `Dispatchers.IO` does not exist).
        //
        // The default Kotlin hierarchy template has no android+jvm group and
        // refuses to coexist with explicit `dependsOn` edges, so the template
        // is disabled in gradle.properties and the edges are declared here.
        val jvmAndroidMain = create("jvmAndroidMain")
        jvmAndroidMain.dependsOn(getByName("commonMain"))
        getByName("androidMain").dependsOn(jvmAndroidMain)
        getByName("jvmMain").dependsOn(jvmAndroidMain)

        // Intermediate source set for code that is byte-identical on the two
        // targets with no OS services to reach for: the JVM console build and
        // the browser. Both are "memory + files allowed, no platform SDK", so
        // one copy serves them, and a second copy is never the right answer.
        //
        // This makes `jvmMain` inherit from two intermediate sets at once — a
        // diamond. The default hierarchy template builds trees, not diamonds,
        // and the template's own group API is broken with
        // `com.android.kotlin.multiplatform.library`, so the edges are declared
        // by hand here. Proven to compile on both targets.
        val desktopWebMain = create("desktopWebMain")
        desktopWebMain.dependsOn(getByName("commonMain"))
        getByName("jvmMain").dependsOn(desktopWebMain)
        getByName("wasmJsMain").dependsOn(desktopWebMain)

        commonMain {
            dependencies {
                // DataStore 1.3.0 is the first version with wasmJs storage
                // backends (WebLocalStorage / WebOpfsStorage).
                api(libs.androidx.datastore.core)
                api(libs.androidx.datastore.core.okio)
                // Navigation 3 on every target: the JetBrains KMP build. Google's
                // `androidx.navigation3` artifacts are Android-only and carry the
                // same packages, so both cannot be on the classpath at once.
                // Google's runtime is published for every target; only its `-ui`
                // artifact is Android-only, and JetBrains publishes that one.
                api(libs.androidx.navigation3.runtime)
                api(libs.jetbrains.navigation3.ui)
                api(libs.jetbrains.lifecycle.viewmodel.navigation3)
                // Ported AuthManager: `synchronized` has no common-Kotlin
                // equivalent, so its 16 locks run on atomicfu monitors.
                api(libs.kotlinx.atomicfu)
                // Compose Multiplatform runtime — Phase 2 of the CMP plan. The
                // minimal set that the proof composable needs: runtime + ui +
                // foundation(/-layout) + material3. The :ui androidMain source
                // set already has the AndroidX-backed compose UI on its
                // classpath; CMP 1.12.x republishes these as the SAME types,
                // so Android's `api(libs.androidx.compose.ui)` keeps compiling
                // unchanged — the compiler sees one merged type tree.
                implementation(libs.compose.runtime)
                implementation(libs.compose.ui)
                implementation(libs.compose.foundation)
                implementation(libs.compose.foundation.layout)
                implementation(libs.compose.material3)
                implementation(libs.haze.core)
                implementation(libs.haze.blur)
                implementation(libs.haze.blur.material3)
                // Adaptive fork (Phase 2). All four artifacts + the
                // navigation-suite chrome so any commonMain composable can
                // build ListDetailPaneScaffold + NavigationSuiteScaffold
                // without reaching for AndroidX.
                implementation(libs.compose.adaptive)
                implementation(libs.compose.adaptive.layout)
                implementation(libs.compose.adaptive.navigation)
                implementation(libs.compose.adaptive.navigation3)
                implementation(libs.compose.material3.adaptive.navigation.suite)
                // Compose Resources: generates the typed `Res` accessor from
                // ui/src/commonMain/composeResources/. Configured by the
                // top-level `compose.resources { }` block at the bottom of
                // this file — without `publicResClass = true` the generated
                // class is `internal` and unreachable from other modules.
                api(compose.components.resources)
                // Multiplatform lifecycle (KMP builds of androidx.lifecycle): ViewModel,
                // viewModelScope, viewModel() and collectAsStateWithLifecycle in shared code.
                api(libs.jetbrains.lifecycle.runtime)
                api(libs.jetbrains.lifecycle.runtime.compose)
                api(libs.jetbrains.lifecycle.viewmodel)
                api(libs.jetbrains.lifecycle.viewmodel.compose)
                // LaTeX rendering — publishes wasm-js/jvm/android variants.
                api(libs.latex.base)
                api(libs.latex.parser)
                api(libs.latex.renderer)
                // Emoji models + Material3 picker — publishes wasm-js/jvm/android variants.
                api(libs.emoji.kt)
                api(libs.emoji.compose)
                // Phase 1: depends on the multiplatform data model + HTTP primitives
                // that already live in :shared.
                api(project(":shared"))
                // :shared keeps kotlinx-serialization as `implementation`, so its Json
                // types are not exported. Shared ViewModels build JsonElement payloads.
                api(libs.kotlinx.serialization.json)
                // Drag-to-reorder for the session rail. `reorderable-wasm-js:3.1.0`
                // publishes a real klib (verified on Maven Central), so this is no
                // longer Android-only.
                api(libs.reorderable)
                // The gateway REST client. :shared keeps ktor-client-core as
                // `implementation`, so it is not exported on :shared's API surface;
                // every target's `ApiClient` needs it now that the implementation
                // lives in commonMain.
                implementation(libs.ktor.client.core)
            }
        }
        commonTest {
            dependencies {
                implementation(kotlin("test"))
                // runComposeUiTest for commonTest (multiplatform) — JVM runs
                // Skiko headless, Android needs the androidx driver; this
                // artifact is the common entry point.
                implementation(libs.compose.ui.test)
                // Asserts the exact request the gateway will receive (URL, method, body,
                // headers) without a network or a live gateway.
                implementation(libs.ktor.client.mock)
            }
        }
        // The native Skiko binary is platform-specific. linux-x64 is the
        // build host; a portable multi-host setup would select by
        // System.getProperty("os.name")/os.arch. The proof test only has to
        // run on this one machine.
        jvmTest {
            dependencies {
                implementation(libs.skiko.awt.runtime.linux.x64)
                // The engine the JUnit Platform launcher looks for.
                runtimeOnly(libs.junit.jupiter.engine)
                runtimeOnly(libs.junit.platform.launcher)
            }
        }
        // Compose desktop runtime — brings in `application { Window { ... } }`
        // (from `androidx.compose.ui:ui`) on the current host's OS. Required
        // for `ui/src/jvmMain/.../Main.kt`, which is the minimal entry point
        // that proves the JVM toolchain end to end. `compose.desktop.currentOs`
        // is the CMP plugin's per-OS alias (skiko-awt, linux-x64, etc.) so
        // the jar the `compose.desktop { application { ... } }` block expects
        // matches the host without a manual platform selector.
        jvmMain {
            dependencies {
                implementation(compose.desktop.currentOs)
                // ktor-client-core arrives from commonMain: the gateway client is
                // shared code now, not a per-target actual.
            }
        }
        // wasmJs needs no extra dependencies: both `createHermesHttpClient()`
        // from `:shared`'s `HermesHttpClient.kt` and the shared `ApiClient`'s
        // `io.ktor.client.HttpClient` resolve from the ktor-client-core
        // dependency added to commonMain above. The engine itself
        // (`ktor-client-js`) is intentionally NOT added — picking a wasmJs Ktor
        // engine is a parent decision. See the .hermes/plans/2026-10-19_*.md
        // notes.
        androidMain {
            // The task provider, not the directory: passing the producer is what registers builtBy,
            // so every consumer of this source root (compile, ktlint's Android source set) knows which
            // task writes it. Passing only the directory left that relation invisible and Gradle
            // failed the lint task with "uses this output ... without declaring a dependency".
            kotlin.srcDir(generateBuildConfig)
            dependencies {
                // Core Android
                api(libs.androidx.core.ktx)
                api(libs.androidx.lifecycle.runtime.ktx)
                api(libs.androidx.activity.compose)
                api(libs.androidx.browser)

                // Arch Components
                api(libs.androidx.lifecycle.runtime.compose)
                api(libs.androidx.lifecycle.viewmodel.compose)

                // Compose
                api(libs.androidx.compose.ui)
                api(libs.androidx.compose.ui.tooling.preview)
                api(libs.androidx.compose.material3)
                api(libs.androidx.compose.material.icons.extended)

                // Networking
                api(libs.ktor.client.core)
                api(libs.kotlinx.serialization.json)
                api(libs.crashwatcher)

                // LaTeX + emoji now come from commonMain (multiplatform artifacts).

                // Image loading
                api(libs.coil.compose)
                api(libs.coil.gif)
                api(libs.coil.network.ktor3)

                // Encrypted storage
                api(libs.androidx.security.crypto)
                api(libs.androidx.datastore)

                // Local database (Room)
                api(libs.androidx.room.runtime)
                api(libs.androidx.room.ktx)
                api(libs.sqlcipher)

                // Navigation

                // Phase 1: depends on the multiplatform data model + HTTP primitives
                // that already live in :shared.
                api(project(":shared"))
            }
        }
    }
}

// Wire the generation task into the Android compilation pipeline so the
// generated file is on the classpath before Kotlin compiles.
tasks.matching {
    it.name == "compileAndroidMainKotlinMetadata" ||
        it.name == "kspAndroidMainKotlin" ||
        it.name == "kspAndroidMain"
}.configureEach {
    dependsOn(generateBuildConfig)
}

// Compose Desktop application descriptor — generates `run`/`runDist`/`createDist`
// tasks for `:ui` and points them at `MainKt.main()` in `ui/src/jvmMain/...`.
// The four CMP desktop source-set names (`commonMain`, `desktopMain`, ...)
// are intentionally NOT used here: this is a JVM target with Compose
// desktop's `application` block, not the standalone desktop plugin's
// source-set layout. `jvmMain` is where the entry lives.
compose.desktop {
    application {
        mainClass = "com.m57.hermescontrol.ui.MainKt"
    }
}

// JVM tests run on the Jupiter engine, like :shared. With useJUnitPlatform() the
// kotlin("test") dependency in commonTest resolves to kotlin-test-junit5 for this
// target instead of the JUnit 4 variant.
tasks.named<Test>("jvmTest") {
    useJUnitPlatform()
}

ktlint {
    version.set(libs.versions.ktlintEngine.get())
    // Compose Resources generates Kotlin under build/generated/ (Res.kt plus the
    // per-platform resource collectors) in a style ktlint rejects - object names,
    // indentation, import order. The files are machine-generated and not ours to
    // style. NOTE: this lambda form excludes the common generated class, but NOT
    // `androidMainResourceCollectors/`, because the Compose plugin registers that
    // directory as a source root after ktlint's filter is applied. The string
    // pattern form (`exclude("**/build/generated/**")`) excludes nothing at all and
    // makes this worse. Open issue: the collectors dir still needs a real exclusion.
    filter {
        exclude { it.file.path.contains("/build/generated/") }
    }
}

// Compose Resources registers its generated Kotlin under build/generated/ as an
// AGP/Android source root, which ktlint's `filter` block does not reach (it covers
// the KMP-level source sets only - which is why Res.kt was excluded but
// androidMainResourceCollectors/ was not). Exclude the generated tree on the lint
// tasks themselves; they are SourceTasks, so this actually applies. Without it the
// gate fails on machine-written files that we do not control the style of.
// `contains`, not `startsWith`: the tasks that read the generated Android source root are named
// `runKtlintCheckOverAndroidMainSourceSet` / `runKtlintFormatOver…`, which do not start with
// "ktlint" — the aggregate `ktlintCheck` does.
//
// Excluding the files is not enough to satisfy Gradle: the generated *directory* is still one of the
// task's input roots, so the lint task is declared to depend on the task that writes it. Both are
// wanted — `exclude` keeps machine-written files out of the gate, `dependsOn` tells Gradle the truth
// about the order instead of letting it fail validation.
tasks.matching { it.name.contains("ktlint") }.configureEach {
    if (this is SourceTask) {
        exclude("**/build/generated/**")
    }
}

// Compose Resources — Phase 2. Generates the typed `Res` accessor from
// ui/src/commonMain/composeResources/.
compose.resources {
    // Required: the default is `internal`, which would leave `Res`
    // unreachable from :app and any other consumer module.
    publicResClass = true
    packageOfResClass = "com.m57.hermescontrol.generated.resources"
    // `auto` only generates when the module has a direct resources
    // dependency; `always` is explicit and survives refactors of how the
    // dependency arrives.
    generateResClass = always
}

// Dev bundle only: webpack's default devtool is `eval`, which the dashboard's
// CSP (`script-src 'self' 'unsafe-inline' 'wasm-unsafe-eval' blob:`) blocks.
// Source maps keep the dev build debuggable without `unsafe-eval`.
tasks.withType<org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpack>().configureEach {
    if (name.contains("Development", ignoreCase = true)) {
        devtool = "source-map"
    }
}

// A browser bundle is only valid for one checkout state. Write the stamp next to ui.js when a
// bundle task actually runs; doLast is deliberate — an up-to-date task must not refresh the stamp
// and make an old bundle look new. serve.py refuses to start unless the stamp matches HEAD/dirty.
tasks.matching {
    it.name == "wasmJsBrowserDistribution" ||
        it.name == "wasmJsBrowserDevelopmentExecutableDistribution" ||
        it.name == "wasmJsBrowserProductionWebpack" ||
        it.name == "wasmJsBrowserDevelopmentWebpack"
}.configureEach {
    val development = name.contains("Development", ignoreCase = true)
    val distDir =
        layout.buildDirectory
            .dir(
                if (development) {
                    "dist/wasmJs/developmentExecutable"
                } else {
                    "dist/wasmJs/productionExecutable"
                },
            ).get().asFile
    val stampHead = sourceHeadVal
    val stampDirty = sourceDirtyVal
    val stampDigest = sourceDigestVal
    inputs.property("pylonSourceHead", stampHead)
    inputs.property("pylonSourceDirty", stampDirty)
    inputs.property("pylonSourceDigest", stampDigest)
    doLast {
        val head = inputs.properties.getValue("pylonSourceHead") as String
        val dirty = inputs.properties.getValue("pylonSourceDirty") as Boolean
        val sourceSha = inputs.properties.getValue("pylonSourceDigest") as String
        if (distDir.resolve("ui.js").isFile) {
            val builtAt = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString()
            val stamp =
                "{\n" +
                    "  \"commit\": \"$head\",\n" +
                    "  \"dirty\": $dirty,\n" +
                    "  \"source_sha256\": \"$sourceSha\",\n" +
                    "  \"built_at\": \"$builtAt\"\n" +
                    "}\n"
            distDir.resolve("build-stamp.json").writeText(stamp)
        }
    }
}
