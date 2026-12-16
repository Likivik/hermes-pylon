{
  description = "HermesControl - Android app for Hermes agent";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
    flake-utils.url = "github:numtide/flake-utils";
  };

  outputs = {
    self,
    nixpkgs,
    flake-utils,
  }:
    flake-utils.lib.eachDefaultSystem (
      system: let
        pkgs = import nixpkgs {
          inherit system;
          config = {
            android_sdk.accept_license = true;
            allowUnfree = true;
          };
        };

        buildToolsVersion = "36.0.0";
        androidSdk =
          (pkgs.androidenv.composeAndroidPackages {
            # Command-line & platform tools
            cmdLineToolsVersion = "11.0";
            platformToolsVersion = "36.0.0";

            # Build tools
            buildToolsVersions = [buildToolsVersion];

            # Target platforms (compileSdk release(37) minorApiLevel=1 — "37.1" yields
            # platform android-37.1 and the android-37.1;google_apis;x86_64 system image;
            # "37" normalises to 37.0 and matches zero images)
            platformVersions = ["37.1"];

            # Emulator + system images for local AVD testing
            includeEmulator = true;
            includeSystemImages = true;
            systemImageTypes = ["google_apis"];
            abiVersions = ["x86_64"];

            # NDK (not needed for this project, but handy)
            includeNDK = false;

            # Extra packages
            extraLicenses = [
              "android-googletv-license"
              "android-sdk-arm-dbt-license"
              "android-sdk-license"
              "android-sdk-preview-license"
              "google-gdk-license"
              "intel-android-extra-license"
              "intel-android-sysimage-license"
              "mips-android-sysimage-license"
            ];
          }).androidsdk;

        # Compose Desktop (Skiko) system libraries. Skiko's
        # `libskiko-linux-x64.so` dlopens libGL, libX11, libfontconfig,
        # libfreetype, libxkbcommon and libstdc++ at runtime. `mkShell`
        # does not propagate the per-package `lib/` into `LD_LIBRARY_PATH`
        # for packages whose libs are not referenced from a propagated
        # build input, so we compute the runtime path explicitly with
        # `pkgs.lib.makeLibraryPath`. Without this, `ldd <libskiko.so>`
        # reports the libraries as `not found` and the JVM's
        # `System.loadLibrary` aborts before any Compose code runs,
        # failing `:ui:jvmTest`'s `runComposeUiTest` on a native-library
        # load error rather than on an assertion.
        # See .hermes/plans/2026-10-16_0030-cmp-phase2-adaptive-design.md.
        skikoRuntimeLibs = with pkgs; [
          libGL
          libx11
          fontconfig
          freetype
          libxkbcommon
          stdenv.cc.cc.lib
        ];
      in {
        devShells.default = pkgs.mkShell {
          buildInputs = with pkgs; [
            # Java 21 (required for AGP 9.x / Gradle 9.x)
            jdk21

            # Android SDK (platforms, build-tools, platform-tools, emulator, system-images)
            androidSdk

            # NOTE: no kotlin/gradle/ktlint here on purpose (see README/toolchain
            # note below). Their versions belong to the build, not to this shell:
            #   - Gradle  -> gradle/wrapper/gradle-wrapper.properties (./gradlew)
            #   - Kotlin  -> libs.versions.toml (Gradle plugin)
            #   - ktlint  -> libs.versions.toml (org.jlleitschuh.gradle.ktlint)
            # Shipping a second copy of any of them is how a local run ends up
            # disagreeing with CI.

            # The local test toolchain (scripts/local-tests.sh, e2e_gateway.py)
            python3
            uv

            # The wasmJs test tier (scripts/local-tests.sh `wasm`). The Kotlin
            # wasm toolchain is configured to use node + yarn from PATH instead
            # of downloading its own copies: those downloads register
            # project-level ivy repos, which settings.gradle.kts forbids
            # (FAIL_ON_PROJECT_REPOS). See shared/build.gradle.kts.
            nodejs
            yarn
          ]
          ++ skikoRuntimeLibs;

          # Make Skiko's `libskiko-linux-x64.so` resolvable at JVM startup.
          # See `skikoRuntimeLibs` above for the rationale and source list.
          LD_LIBRARY_PATH = pkgs.lib.makeLibraryPath skikoRuntimeLibs;

          # Point everything at the Nix-managed SDK
          ANDROID_HOME = "${androidSdk}/libexec/android-sdk";
          ANDROID_SDK_ROOT = "${androidSdk}/libexec/android-sdk";
          JAVA_HOME = "${pkgs.jdk21}";

          shellHook = ''
            echo " HermesControl Android dev shell"
            echo "   Java:              $(java -version 2>&1 | head -1)"
            echo "   ANDROID_HOME: $ANDROID_HOME"
            echo ""

            # Make sure the android CLI from ~/.local/bin is on PATH
            export PATH="$HOME/.local/bin:$PATH"

            # Writable, repo-local gradle home. This MUST be exported from the
            # shellHook: as a plain mkShell attribute the value stays the literal
            # string "$PWD/.gradle-home" and gradle creates a directory named
            # '$PWD' in the repo root.
            export GRADLE_USER_HOME="$PWD/.gradle-home"
            mkdir -p "$GRADLE_USER_HOME"
          '';
        };
      }
    );
}
