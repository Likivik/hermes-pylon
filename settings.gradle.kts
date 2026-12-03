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
