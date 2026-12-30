plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

// The glass kit: colours, surfaces, typography and the switch. No dependencies, no app code.
// Copy this folder into another project, include it as a module, and the look comes with it.
android {
    namespace = "dev.glasskit"
    compileSdk = 34

    // On, and the comment that used to stand here said otherwise. It described a Gradle cache without
    // com.android.tools.lint:lint-gradle, and the :app module reverted that setting while this one kept
    // it - so the module the app is built on was the one still skipping the release checks, and the file
    // said it was a temporary measure that had already been undone a module over. A lint error in the
    // app's own module was reported while this module's were not.
    //
    // abortOnError is not set, so a lint error here is reported and does not stop the artifact: NewApi on
    // a minSdk 26 app is a crash on an older phone, which is exactly the defect a phone test finds late,
    // and a report nobody has to fight is one that gets read.
    lint {
        checkReleaseBuilds = true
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
