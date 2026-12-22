import java.io.FileInputStream
import java.security.KeyStore
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

dependencies {
    implementation(project(":ui-kit"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.12.2")
    testImplementation("androidx.test:core:1.5.0")
}

android {
    namespace = "com.fishbot"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.fishbot"
        minSdk = 26
        targetSdk = 34
        versionCode = 117
        versionName = "1.6.2"
    }

    // One fixed key for every build, from a keystore committed in this repo.
    // Android refuses an update whose signing certificate differs from the installed
    // app, so the key must never come from a default location or a generated keystore.
    signingConfigs {
        create("fixed") {
            storeFile = rootProject.file("keystore.jks")
            storeType = "PKCS12"
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("fixed")
        }
        getByName("release") {
            signingConfig = signingConfigs.getByName("fixed")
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

fun keystoreCertSha256(): String {
    val store = rootProject.file("keystore.jks")
    if (!store.isFile) {
        throw GradleException("keystore.jks is missing from the repo root: builds would be signed with a different key and would not install over the old app")
    }
    val ks = KeyStore.getInstance("PKCS12")
    FileInputStream(store).use { ks.load(it, "android".toCharArray()) }
    val cert = ks.getCertificate("androiddebugkey")
        ?: throw GradleException("keystore.jks has no androiddebugkey entry")
    return MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString(":") { "%02X".format(it) }
}

// Fails loudly if the repo keystore is missing or unreadable, and prints the signing
// certificate on every build so a changed key is visible immediately.
val verifyKeystore by tasks.registering {
    doLast {
        logger.lifecycle("signing env: user.home=${System.getProperty("user.home")} " +
            "ANDROID_USER_HOME=${System.getenv("ANDROID_USER_HOME")} " +
            "ANDROID_PREFS_ROOT=${System.getenv("ANDROID_PREFS_ROOT")} " +
            "ANDROID_SDK_HOME=${System.getenv("ANDROID_SDK_HOME")} " +
            "legacyDebugKeystore=${File(System.getProperty("user.home"), ".android/debug.keystore").isFile}")
        logger.lifecycle("Signing certificate SHA-256: ${keystoreCertSha256()}")
    }
}

// Checks the packaged APK itself against keystore.jks, so a silent key change cannot ship.
val verifyApkSigning by tasks.registering {
    doLast {
        val want = keystoreCertSha256()
        val apk = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk").get().asFile
        if (!apk.isFile) throw GradleException("APK not found at ${apk.path} - run assembleDebug first")
        val sdk = sequenceOf(
            System.getenv("ANDROID_SDK_ROOT"),
            System.getenv("ANDROID_HOME"),
            runCatching { android.sdkDirectory.absolutePath }.getOrNull()
        ).filterNotNull().map(::File).firstOrNull { File(it, "build-tools").isDirectory }
        val apksigner = sdk?.resolve("build-tools")?.listFiles()?.sortedBy { it.name }
            ?.map { it.resolve("apksigner") }?.lastOrNull { it.canExecute() }
        if (apksigner == null) {
            logger.lifecycle("apksigner not found - skipped the APK certificate check")
            return@doLast
        }
        // apksigner writes its report to stderr, so merge the streams in a shell.
        val script = "\"${apksigner.absolutePath}\" verify --print-certs \"${apk.absolutePath}\" 2>&1 || true"
        val raw = providers.exec {
            commandLine("bash", "-c", script)
        }.standardOutput.asText.get()
        val got = raw.lineSequence()
            .firstOrNull { it.contains("certificate SHA-256 digest:") }
            ?.substringAfter("digest:")?.trim()?.replace(":", "")?.uppercase()?.ifEmpty { null }
        logger.lifecycle("APK signing certificate SHA-256: $got")
        if (got == null || got != want.replace(":", "")) {
            throw GradleException("APK is not signed with keystore.jks - updates would fail to install")
        }
        logger.lifecycle("OK: the APK is signed with keystore.jks")
    }
}

tasks.matching { it.name == "preDebugBuild" }.configureEach { dependsOn(verifyKeystore) }

// packageDebug produces the APK, so the check runs on every assembleDebug build.
tasks.matching { it.name == "packageDebug" }.configureEach { finalizedBy(verifyApkSigning) }
