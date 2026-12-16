pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        // Declared only: resolved solely when -Ppylon.hotReload is passed.
        id("org.jetbrains.compose.hot-reload") version "1.4.0-alpha01"
    }
    resolutionStrategy {
        eachPlugin {
            if (requested.id.id == "org.jetbrains.compose.hot-reload") {
                // The Compose plugin pulls hot-reload 1.3.0 transitively (desktop-only);
                // force the Android-capable 1.4 line when the flag asks for it.
                useModule(
                    "org.jetbrains.compose.hot-reload:hot-reload-gradle-plugin:${requested.version}",
                )
            }
        }
    }
}
dependencyResolutionManagement {
    // KGP's BinaryenExtension adds its own repository (github.com/WebAssembly/binaryen releases)
    // when the wasm targets are configured. That URL is not a Maven layout, so it cannot be
    // declared here instead; FAIL_ON_PROJECT_REPOS therefore breaks every production wasm build.
    // PREFER_PROJECT keeps this project's repositories first and lets that one plugin repo through.
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    repositories {
        google {
            content {
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
            }
        }
        mavenCentral()
        // Likivik patch: CrashWatcher (crash/ANR capture) is distributed via JitPack.
        maven { url = uri("https://jitpack.io") }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "HermesControl"
include(":app")
include(":shared")
include(":ui")
