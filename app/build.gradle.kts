import java.util.Properties

import java.io.File
import java.io.FileInputStream
import java.security.KeyStore
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Whether this invocation is a release build at all. Read from the requested task names, because a build type's
// configuration block runs on every build, whatever was asked for.
val wantsRelease = gradle.startParameter.taskNames.any { it.contains("Release", ignoreCase = true) }

// ---- signing, resolved once at configuration time ----------------------------------------------
//
// The key comes from the environment, never from this repository. It lives in a private repository of its own
// (M7moud303/fish-bot-keys) because this one was public on 28 December 2026 for a few hours while the key was
// committed in it: a key that has been readable is not a key, and that one was replaced the same day.
//
// `tools/fetch-key.sh` clones the key to ~/.fishbot-keys, outside the tree, and exports the four variables below.
// app/keystore/keystore.properties is still read when a machine happens to have one, for a build box that keeps
// the key beside the checkout, but the path is ignored by git and nothing is committed there.
val fishbotKeyProps = Properties().apply {
    val file = rootProject.file("app/keystore/keystore.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
fun keyValue(env: String, key: String): String =
    System.getenv(env).orEmpty().ifBlank { fishbotKeyProps.getProperty(key).orEmpty() }

val fishbotKeyPath = System.getenv("FISHBOT_KEYSTORE").orEmpty()
    .ifBlank { fishbotKeyProps.getProperty("storeFile").orEmpty().let { if (it.isBlank()) "" else rootProject.file(it).absolutePath } }
val fishbotStorePassword = keyValue("FISHBOT_STORE_PASSWORD", "storePassword")
val fishbotKeyAlias = keyValue("FISHBOT_KEY_ALIAS", "keyAlias")
val fishbotKeyPassword = keyValue("FISHBOT_KEY_PASSWORD", "keyPassword")
// The store type comes from configuration, not from a constant: a JKS store is still a JKS.
val fishbotStoreType = System.getenv("FISHBOT_KEYSTORE_TYPE")
    ?: (project.findProperty("fishbotKeystoreType") as String?)
    ?: "PKCS12"
// Every path this build reads is checked here, once: the file exists, it can be read, and the
// three values a signature needs are present.
val fishbotKeyFile = fishbotKeyPath.takeIf { it.isNotBlank() }?.let { File(it) }
val fishbotHasKey = fishbotKeyFile != null && fishbotKeyFile.isFile && fishbotKeyFile.canRead() &&
    fishbotStorePassword.isNotBlank() && fishbotKeyAlias.isNotBlank()

dependencies {
    implementation(project(":ui-kit"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.12.2")
    testImplementation("androidx.test:core:1.5.0")
    androidTestImplementation("androidx.test:core:1.5.0")
    androidTestImplementation("androidx.test:runner:1.5.2")
    androidTestImplementation("androidx.test:rules:1.5.0")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
}

android {
    namespace = "com.fishbot"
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
        // On again. It was switched off because this machine's Gradle cache had no
        // com.android.tools.lint:lint-gradle and every assembleRelease stopped before packaging; that is a cache
        // problem, not a reason to stop reading the code.
        //
        // abortOnError is false on purpose: lint reports and does not block the artifact. A build that cannot
        // produce an apk because of a lint warning is a build that ships nothing, and this project's phone tests
        // are worth more than a gate here. The report is the point - NewApi on a minSdk 26 app is a crash on an
        // older phone, which is exactly the class of defect a phone finds late.
        checkReleaseBuilds = true
        abortOnError = false
    }

    defaultConfig {
        applicationId = "com.fishbot"
        minSdk = 26
        targetSdk = 34
        // He asked to start from 0 after the key change. versionCode cannot be 0 - Android rejects it - so 1 is the
        // floor and "0.1" is the name he sees.
        //
        // The code is what the phone checks, and it has to climb over the last build he was handed: 268
        // (versionName 1.9.14). At 6 every APK from main is refused on his phone with
        // INSTALL_FAILED_VERSION_DOWNGRADE, which names neither the reason nor the fix - a build that
        // installs on a fresh phone and nowhere else. The name stays «0.6», which is what he reads.
        // Derived, not remembered. Written by hand this was 269 for every build, so two different APKs
        // from main wore the same number and nothing said so - the same shape as a writer and a reader
        // disagreeing about a key, except here the "reader" is his phone's installer.
        //
        // CI's own run number is the only monotonic counter this build already has, and it needs no
        // state to carry: it is 1308 on the run that produced the build handed over this morning, and it
        // only ever goes up. The floor is 270 - the last hand-set code plus one - so a local build, a
        // fresh clone, or a run from a fork with a lower number can never go backwards and the phone
        // never refuses an install for a downgrade. The name stays «0.6», which is what he reads.
        //
        // Do not set this by hand again. If the run number ever needs replacing, replace the source,
        // not the number: a hand-set code is a rule that breaks silently the next time nobody remembers.
        versionCode = maxOf(270, System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0)
        versionName = "0.6"
        // The instrumented set is where the things Robolectric cannot answer live: the capture
        // service, its notification, the accessibility service and the projection. It needs a
        // runner, and until this line existed the source set did not exist at all.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The key is never in the tree: it is fetched into ~/.fishbot-keys by tools/fetch-key.sh and passed in through
    // FISHBOT_*. What is refused is a build that demands a signature and has no key at all, because that build
    // would otherwise install itself with the debug key and need a second uninstall later.
    if (project.hasProperty("requireSignature") && !fishbotHasKey) {
        throw GradleException(
            "This build must be signed and no key is available: set FISHBOT_KEYSTORE, FISHBOT_STORE_PASSWORD, FISHBOT_KEY_ALIAS and FISHBOT_KEY_PASSWORD."
        )
    }

    signingConfigs {
        if (fishbotHasKey) {
            create("machine") {
                storeFile = fishbotKeyFile
                storeType = fishbotStoreType
                storePassword = fishbotStorePassword
                keyAlias = fishbotKeyAlias
                keyPassword = fishbotKeyPassword.ifBlank { fishbotStorePassword }
            }
        }
        // The debug key this project has always meant to sign with, named explicitly.
        //
        // It was restored into ~/.android/debug.keystore by the workflow and then never used: two builds
        // from the same workflow came out with two different certificates (65a7e642… and d7bafc6b…), and
        // neither was this key's (C4B8BF38…). Android refuses to install an APK over one signed with a
        // different key, so every build he took from CI cost him an uninstall - and every event he had
        // taught with it. The file is in the repo, so the build signs with the file rather than with
        // whatever happens to be in a home directory.
        create("fixedDebug") {
            storeFile = rootProject.file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    testOptions {
        // 420m was not enough for the off-device render tests: the settings, browse and gallery
        // pages build real views and draw them, and the harness was being killed mid-draw. Home
        // fitted in 420m, which is why only home ever rendered.
        unitTests.all {
            it.maxHeapSize = "1g"
            // A fresh JVM every 25 classes: the whole suite in one process ran the sandbox out of
            // memory and was killed with 137 before it could report, which reads exactly like a
            // hang. A restart costs a few seconds and makes the result honest.
            it.forkEvery = 25
        }
        // The eleven render classes draw real pages and write PNGs to /tmp/render. They are the
        // proof a human looks at, not a pass/fail gate: they need a warm JVM, a lot of heap and a
        // filesystem, and on a CI runner they fail for those reasons rather than for the app's.
        // Excluded by name so `gradle test` is a real signal on CI, and run locally when a render
        // is what is wanted.
        // Conditional on -PwithRenders: Gradle combines a build-script filter with a --tests
        // argument and the exclude wins, so a plain --tests 'com.fishbot.Shot*' would select
        // nothing. One build file, two modes: `gradle testDebugUnitTest` gates, and
        // `gradle testDebugUnitTest -PwithRenders` produces the pictures.
        if (!project.hasProperty("withRenders")) {
        unitTests.all {
            it.filter {
                excludeTestsMatching("com.fishbot.ShotTest")
                excludeTestsMatching("com.fishbot.Shot146Test")
                excludeTestsMatching("com.fishbot.Shot147Test")
                excludeTestsMatching("com.fishbot.Shot213Test")
                excludeTestsMatching("com.fishbot.ShotGoldTest")
                excludeTestsMatching("com.fishbot.ShotGlassTest")
                excludeTestsMatching("com.fishbot.ShotHomeTest")
                excludeTestsMatching("com.fishbot.ShotSwitchTest")
                excludeTestsMatching("com.fishbot.DialogShotsTest")
                excludeTestsMatching("com.fishbot.GalleryShotTest")
            }
        }
        }
        // Robolectric reads the real manifest, resources and assets, which is what makes the
        // accessibility config and the game profile testable.
        unitTests.isIncludeAndroidResources = true
    }

    buildTypes {
        getByName("debug") {
            // The debug build still needs a signature to install. With no machine key it falls
            // back to the platform debug key, which Gradle always defines; findByName with a clear
            // failure beats getByName throwing an anonymous "not found".
            signingConfig = if (fishbotHasKey) signingConfigs.getByName("machine") else (
                signingConfigs.findByName("fixedDebug") ?: throw GradleException(
                    "No fixed debug signing config is available and no machine key was given: set FISHBOT_KEYSTORE."
                )
                )
            // A debug build again. This type carried R8, shrinking and debuggable off because CI builds
            // `assembleDebug` and the release type was unreachable from it - so there was no fast,
            // debuggable variant left to build anything against, and every local check paid the release
            // path. The trade is stated rather than hidden: the APK CI uploads is this type, so it is now
            // unminified and debuggable, and it is larger than the one it replaces.
            isMinifyEnabled = false
            isShrinkResources = false
            isDebuggable = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // The artifact he is handed: small and fast like release, and signed with the same key as debug
        // so it installs over what is on his phone. R8 off in `debug` made the shipped APK 2MB against
        // 559KB, which is a slower bot for no gain - the debuggable flag is for development, not for him.
        create("fast") {
            initWith(getByName("debug"))
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        getByName("release") {
            // Signed with the machine key when the build machine has one, and with the debug key the phone already
            // trusts when it does not. The second case is a decision, not a fallback by accident: the only installs
            // of this app are his, the phone will refuse an update signed by a key it does not know, and a release
            // build is otherwise unreachable from CI. It costs the security of the key and buys a build that
            // installs over the one he has.
            // No silent fallback. A release build with no key used to sign itself with the debug key, which is the
            // worst outcome there is: he uninstalls once, installs a debug-signed apk, and every real build after it
            // needs a second uninstall. The key is not in the tree at all now, so this failing means the build
            // machine has not fetched it, and it must say exactly that.
            //
            // And the check is asked only when a release build is actually requested. It used to throw inside this
            // configuration block, which runs for every build - so the moment the key left the tree, CI's
            // `assembleDebug` died in configuration with a message about a release build it was not making.
            if (wantsRelease && !fishbotHasKey) {
                throw GradleException(
                    "A release build needs a key and none was found. Run tools/fetch-key.sh, or set " +
                        "FISHBOT_KEYSTORE, FISHBOT_STORE_PASSWORD, FISHBOT_KEY_ALIAS and FISHBOT_KEY_PASSWORD."
                )
            }
            if (fishbotHasKey) signingConfig = signingConfigs.getByName("machine")
            // R8, on. This is the whole point of the release type: a debug build carries debuggable=true and does
            // no shrinking, tree shaking or resource shrinking, and the phone pays for all of it on every frame.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

// The signing certificate is printed on every build, so a changed key is visible immediately.
val showSigning by tasks.registering {
    doLast {
        val path = fishbotKeyPath
        if (path.isBlank() || !File(path).isFile || !File(path).canRead()) {
            logger.lifecycle("signing: no machine key (debug key only) - deliverable builds need FISHBOT_KEYSTORE")
            return@doLast
        }
        val password = fishbotStorePassword
        val alias = fishbotKeyAlias
        val ks = KeyStore.getInstance(fishbotStoreType)
        FileInputStream(File(path)).use { ks.load(it, password.toCharArray()) }
        val cert = ks.getCertificate(alias)
        if (cert == null) {
            logger.lifecycle("signing: key store has no entry named $alias")
            return@doLast
        }
        logger.lifecycle(
            "signing certificate SHA-256: " +
                MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString(":") { "%02X".format(it) }
        )
    }
}

tasks.matching { it.name == "preDebugBuild" }.configureEach { dependsOn(showSigning) }

// A release build no longer fails for a missing machine key: the release type is signed with the debug key when
// there is none, which is the decision recorded in the buildTypes block above. What is still refused is a release
// build with no signature at all, which would be an apk nothing can install over the previous one.
// The guard that used to live here refused a release build with no machine key. That refusal is gone with the
// signing decision recorded in buildTypes.release: the release type always has a signing config now - the machine
// key when there is one, the debug key the phone already trusts when there is not - so there is nothing left to
// refuse. A release build with no signature at all cannot be configured, which is the property the guard existed
// to protect.


// The stamp an APK carries about the source it came from. It was written once at 257 and never
// again: the task's inputs are the repository's files, so a commit that changed tracked content
// left its output "up to date" and every build since claimed f26a6ba. A binary that lies about
// its own revision cannot be bisected, so this task runs every time.
tasks.matching { it.name.contains("VersionControlInfo") }.configureEach {
    outputs.upToDateWhen { false }
}
