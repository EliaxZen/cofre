plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ktlint)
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
    implementation(libs.bouncycastle)
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.profileinstaller)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
