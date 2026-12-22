import java.io.File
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
        versionCode = 132
        versionName = "1.7.14"
    }

    // One fixed key for every build, from a keystore committed in this repo.
    // Android refuses an update whose signing certificate differs from the installed
    // app, so the key must never come from a default location or a generated keystore.
    // Signing comes from the machine, never from the tree. A committed key is refused outright.
    val committedKey = listOf("keystore.jks", "debug.keystore.b64").map { rootProject.file(it) }
        .firstOrNull { it.exists() }
    if (committedKey != null) {
        throw GradleException(
            "A signing key is committed in the tree (${committedKey.name}). Remove it: keys belong to the build machine, not the repo."
        )
    }
    val keyPath = System.getenv("FISHBOT_KEYSTORE").orEmpty()
    val keyStorePassword = System.getenv("FISHBOT_STORE_PASSWORD").orEmpty()
    val keyAliasName = System.getenv("FISHBOT_KEY_ALIAS").orEmpty()
    val keyPasswordValue = System.getenv("FISHBOT_KEY_PASSWORD").orEmpty()
    val hasKey = keyPath.isNotBlank() && File(keyPath).isFile &&
        keyStorePassword.isNotBlank() && keyAliasName.isNotBlank()
    if (project.hasProperty("requireSignature") && !hasKey) {
        throw GradleException(
            "This build must be signed and no key is available: set FISHBOT_KEYSTORE, FISHBOT_STORE_PASSWORD, FISHBOT_KEY_ALIAS and FISHBOT_KEY_PASSWORD."
        )
    }

    signingConfigs {
        if (hasKey) {
            create("machine") {
                storeFile = File(keyPath)
                storePassword = keyStorePassword
                keyAlias = keyAliasName
                keyPassword = keyPasswordValue.ifBlank { keyStorePassword }
            }
        }
    }

    testOptions {
        // Robolectric reads the real manifest, resources and assets, which is what makes the
        // accessibility config and the game profile testable.
        unitTests.isIncludeAndroidResources = true
    }

    buildTypes {
        getByName("debug") {
            signingConfig = if (hasKey) signingConfigs.getByName("machine") else signingConfigs.getByName("debug")
        }
        getByName("release") {
            signingConfig = if (hasKey) signingConfigs.getByName("machine") else signingConfigs.getByName("debug")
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
        val path = System.getenv("FISHBOT_KEYSTORE").orEmpty()
        if (path.isBlank() || !File(path).isFile) {
            logger.lifecycle("signing: no machine key (debug key only) - deliverable builds need FISHBOT_KEYSTORE")
            return@doLast
        }
        val password = System.getenv("FISHBOT_STORE_PASSWORD").orEmpty()
        val alias = System.getenv("FISHBOT_KEY_ALIAS").orEmpty()
        val ks = KeyStore.getInstance("PKCS12")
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

