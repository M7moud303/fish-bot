plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

// The glass kit: colours, surfaces, typography and the switch. No dependencies, no app code.
// Copy this folder into another project, include it as a module, and the look comes with it.
android {
    namespace = "dev.glasskit"
    compileSdk = 34

    // TEMPORARY, and to be reverted the moment the dependency is available: this machine's Gradle
    // cache has no com.android.tools.lint:lint-gradle:31.5.2, so every :app:assembleRelease stops at
    // :ui-kit:extractReleaseAnnotations or :app:lintVitalAnalyzeRelease before packaging. Only the
    // release path is switched off here; abortOnError is deliberately NOT set, so a lint error in a
    // build that does run lint is still fatal.
    //
    // What it costs while it is off: NewApi, and every other release-only check. On a minSdk 26 app
    // that is a crash on an older phone rather than a build error, which is exactly the class of
    // defect a phone test finds late. Revert this block as soon as lint-gradle is in the cache, or
    // when the build moves to a machine that has it - 241 was assembled and signed on one tonight.
    lint {
        checkReleaseBuilds = false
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
