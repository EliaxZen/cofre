plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.baselineprofile)
}

val appVersion = rootProject.file("version.txt").readText().trim()
val versionParts =
    Regex("""(\d+)\.(\d+)\.(\d+)""").matchEntire(appVersion)?.groupValues
        ?: throw GradleException("version.txt must be MAJOR.MINOR.PATCH, got '$appVersion'")
val (vMajor, vMinor, vPatch) = versionParts.drop(1).map { it.toInt() }

fun cofreEnv(name: String): String? = System.getenv(name)?.takeUnless { it.isBlank() }

// Release signing comes from CI env vars; absent means an unsigned release.
val keystorePath: String? = cofreEnv("COFRE_KEYSTORE_PATH")

android {
    namespace = "io.github.eliaxzen.cofre"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "io.github.eliaxzen.cofre"
        minSdk = 30
        targetSdk = 37
        versionName = appVersion
        versionCode = vMajor * 10000 + vMinor * 100 + vPatch
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = cofreEnv("COFRE_KEYSTORE_PASSWORD")
                keyAlias = cofreEnv("COFRE_KEY_ALIAS")
                keyPassword = cofreEnv("COFRE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// Perf-only seeder (500 items, unlock timer): only in the variants the baselineprofile plugin adds, never in debug/release.
androidComponents {
    finalizeDsl { ext ->
        listOf("nonMinifiedRelease", "benchmarkRelease").forEach {
            // Own package: the generator's `pm clear` must never reach the real app (or its vault).
            ext.buildTypes.getByName(it).applicationIdSuffix = ".perf"
            ext.sourceSets.getByName(it).apply {
                kotlin.directories.add("src/perfseed/kotlin")
                manifest.srcFile("src/$it/AndroidManifest.xml")
            }
        }
    }
}

baselineProfile {
    // Generate on demand (./gradlew :app:generateBaselineProfile with a device), commit the result under src/main.
    automaticGenerationDuringBuild = false
    saveInSrc = true
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.animation)
    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.process)
    implementation(libs.core.ktx)
    implementation(libs.fragment)
    implementation(libs.biometric)
    implementation(libs.coroutines.android)
    implementation(libs.argon2kt)
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.profileinstaller)
    baselineProfile(project(":baselineprofile"))

    testImplementation(libs.junit)
    testImplementation(libs.bouncycastle)
    testImplementation(libs.org.json)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.bouncycastle)
}
