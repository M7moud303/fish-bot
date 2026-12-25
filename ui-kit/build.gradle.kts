plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

// The glass kit: colours, surfaces, typography and the switch. No dependencies, no app code.
// Copy this folder into another project, include it as a module, and the look comes with it.
android {
    namespace = "dev.glasskit"
    compileSdk = 34

    // Lint's release tasks need com.android.tools.lint:lint-gradle, which the build machine cannot
    // fetch offline; without this the release APK cannot be assembled at all. Lint still runs where
    // it can; the release build does not depend on it.
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
