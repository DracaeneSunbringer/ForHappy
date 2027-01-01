# AGENTS.md

This file documents the exact local build, test, formatting, linting, and pre-commit commands used by ForHappy and its GitHub Actions CI workflows.

## Toolchains

- **Gradle**: Always use the committed wrapper `./gradlew` (pinned to Gradle 8.13 in `gradle/wrapper/gradle-wrapper.properties`). Do not invoke a system `gradle` binary.
- **JDK**: JDK 17 (matches `compileOptions` and `kotlinOptions.jvmTarget` in `app/build.gradle.kts`).
- **Rust**: Pinned via `rust-toolchain.toml` (`stable` channel with `rustfmt` and `clippy` components).

## Local Quality & Test Commands (matching `.github/workflows/ci.yml`)

### Android (Kotlin / Gradle)

```bash
# Check Kotlin and Gradle Kotlin DSL formatting (ktlint via Spotless)
./gradlew spotlessCheck

# Auto-format Kotlin and Gradle Kotlin DSL files
./gradlew spotlessApply

# Run strict Android Lint (uses app/lint-baseline.xml for legacy findings)
./gradlew :app:lintDebug

# Run all Kotlin unit tests and assemble the debug APK
./gradlew testDebugUnitTest assembleDebug
```

Combined command executed by the `android` CI job:

```bash
./gradlew spotlessCheck :app:lintDebug testDebugUnitTest assembleDebug
```

### Rust (`rust/forhappy-net`)

```bash
# Check Rust formatting
cargo fmt --manifest-path rust/forhappy-net/Cargo.toml --check

# Auto-format Rust code
cargo fmt --manifest-path rust/forhappy-net/Cargo.toml

# Run Clippy with warnings denied
cargo clippy --manifest-path rust/forhappy-net/Cargo.toml --all-targets -- -D warnings

# Run Rust unit tests with locked Cargo.lock
cargo test --manifest-path rust/forhappy-net/Cargo.toml --locked
```

### Pre-commit Guardrails

```bash
# Install git hooks
pre-commit install

# Run all configured hooks across the repository
pre-commit run --all-files
```

## Release Builds (Fail-Closed)

`./gradlew assembleRelease` enforces two fail-closed checks in `app/build.gradle.kts`:

1. **Release signing (`verifyReleaseSigningConfig`)**: Requires `KEYSTORE_FILE` (pointing to an existing keystore file), `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD`. Release builds never fall back to debug signing.
2. **Native library (`verifyReleaseNativeLibs`)**: Requires `app/src/main/jniLibs/arm64-v8a/libforhappy_net.so` to exist and be non-empty before JNI packaging:

```bash
cargo ndk --manifest-path rust/forhappy-net/Cargo.toml -t arm64-v8a -P 26 -o app/src/main/jniLibs build --release
./gradlew assembleRelease
```

Debug builds (`./gradlew assembleDebug`) and unit tests (`./gradlew testDebugUnitTest`) do not require release signing credentials.
