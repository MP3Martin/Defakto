import java.util.Properties
import java.io.FileInputStream
import java.util.concurrent.TimeUnit
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

data class VersionTag(val major: Int, val minor: Int, val patch: Int) {
    val name: String get() = "$major.$minor.$patch"
    val code: Int get() = major * 10000 + minor * 100 + patch
}

fun latestVersionTag(): VersionTag? {
    val process = runCatching {
        ProcessBuilder("git", "tag", "--list", "v*", "--sort=-v:refname")
            .directory(rootDir)
            .redirectErrorStream(true)
            .start()
    }.getOrNull() ?: return null
    val output = process.inputStream.bufferedReader().use { it.readText() }
    if (!process.waitFor(10, TimeUnit.SECONDS)) {
        process.destroyForcibly()
        return null
    }
    if (process.exitValue() != 0) return null
    val semver = Regex("""^v(\d+)\.(\d+)\.(\d+)$""")
    return output.lineSequence().mapNotNull { raw ->
        val match = semver.matchEntire(raw.trim()) ?: return@mapNotNull null
        VersionTag(
            major = match.groupValues[1].toInt(),
            minor = match.groupValues[2].toInt(),
            patch = match.groupValues[3].toInt(),
        )
    }.firstOrNull()
}

// CI release builds pass -PversionName and -PversionCode from the release tag.
// Local builds derive a dev version from the latest vMAJOR.MINOR.PATCH tag.
// Tags are fetched by checkout (fetch-depth: 0) in release.yml and via git fetch --tags locally.
val latestTag by lazy { latestVersionTag() }
val resolvedVersionName = providers.gradleProperty("versionName").orNull
    ?: latestTag?.let { "${it.name}-dev" }
    ?: "0.0.0-dev"
val resolvedVersionCode = providers.gradleProperty("versionCode").orNull?.toIntOrNull()
    ?: latestTag?.code
    ?: 1

val keystoreProps = Properties()
val keystoreFile = rootProject.file("keystore.properties")
if (keystoreFile.exists()) {
    FileInputStream(keystoreFile).use { keystoreProps.load(it) }
}

android {
    namespace = "xyz.mp3martin.defakto"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "xyz.mp3martin.defakto"
        minSdk = 26
        targetSdk = 35
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        if (keystoreFile.exists()) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile") ?: "")
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (keystoreFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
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
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.backdrop)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.zxing.core)
    implementation(libs.play.services.auth)
    implementation(libs.shapes)
    implementation(libs.appupdate)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.android)
    // Real org.json implementation for local unit tests (android.jar stubs throw "not mocked").
    testImplementation("org.json:json:20240303")
    // Real SQLite driver so Room migration SQL can run on the JVM in unit tests.
    testImplementation("org.xerial:sqlite-jdbc:3.45.3.0")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
