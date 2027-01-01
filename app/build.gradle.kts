import org.gradle.api.GradleException
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.File

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.jinhuan.forhappy"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jinhuan.forhappy"
        minSdk = 26
        targetSdk = 35
        versionCode = 28
        versionName = "0.2.21"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    val releaseKeystorePath = System.getenv("KEYSTORE_FILE")?.trim().orEmpty()
    val releaseKeystoreFile = releaseKeystorePath.takeIf { it.isNotEmpty() }?.let(::File)
    val releaseKeystorePassword = System.getenv("KEYSTORE_PASSWORD")?.trim().orEmpty()
    val releaseKeyAlias = System.getenv("KEY_ALIAS")?.trim().orEmpty()
    val releaseKeyPassword = System.getenv("KEY_PASSWORD")?.trim().orEmpty()
    val hasCompleteReleaseSigningConfig =
        releaseKeystoreFile != null &&
            releaseKeystoreFile.isFile &&
            releaseKeystorePassword.isNotEmpty() &&
            releaseKeyAlias.isNotEmpty() &&
            releaseKeyPassword.isNotEmpty()

    signingConfigs {
        if (hasCompleteReleaseSigningConfig) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
            keepDebugSymbols += "**/*.so"
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            excludes += "META-INF/DEPENDENCIES"
            excludes += "META-INF/LICENSE*"
            excludes += "META-INF/NOTICE*"
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    lint {
        abortOnError = true
        warningsAsErrors = true
        checkReleaseBuilds = true
        baseline = file("lint-baseline.xml")
        disable +=
            setOf(
                "AndroidGradlePluginVersion",
                "GradleDependency",
                "NewerVersionAvailable",
            )
    }
}

val verifyReleaseSigningConfig by tasks.registering {
    group = "verification"
    description = "Verifies that release signing environment variables are configured before release builds."
    doLast {
        val keystorePath = System.getenv("KEYSTORE_FILE")?.trim().orEmpty()
        val keystoreFile = keystorePath.takeIf { it.isNotEmpty() }?.let(::File)
        val missing = mutableListOf<String>()
        if (keystoreFile == null || !keystoreFile.isFile) {
            missing += "KEYSTORE_FILE (must point to an existing keystore file)"
        }
        if (System.getenv("KEYSTORE_PASSWORD").isNullOrBlank()) {
            missing += "KEYSTORE_PASSWORD"
        }
        if (System.getenv("KEY_ALIAS").isNullOrBlank()) {
            missing += "KEY_ALIAS"
        }
        if (System.getenv("KEY_PASSWORD").isNullOrBlank()) {
            missing += "KEY_PASSWORD"
        }
        if (missing.isNotEmpty()) {
            throw GradleException(
                "Release build aborted: missing or invalid signing configuration: ${missing.joinToString(", ")}. " +
                    "Set KEYSTORE_FILE, KEYSTORE_PASSWORD, KEY_ALIAS, and KEY_PASSWORD before running assembleRelease.",
            )
        }
    }
}

val verifyReleaseNativeLibs by tasks.registering {
    group = "verification"
    description = "Verifies that libforhappy_net.so has been compiled for arm64-v8a before release JNI packaging."
    doLast {
        val nativeLib = file("src/main/jniLibs/arm64-v8a/libforhappy_net.so")
        if (!nativeLib.isFile || nativeLib.length() == 0L) {
            throw GradleException(
                "Release build aborted: missing or empty native library at ${nativeLib.path}. " +
                    "Build it first with: cargo ndk --manifest-path rust/forhappy-net/Cargo.toml " +
                    "-t arm64-v8a -P 26 -o app/src/main/jniLibs build --release",
            )
        }
    }
}

tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    dependsOn(verifyReleaseSigningConfig)
}

tasks.matching { it.name == "mergeReleaseJniLibFolders" }.configureEach {
    dependsOn(verifyReleaseNativeLibs)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.webkit)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.gif)
    implementation(libs.jsoup)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
