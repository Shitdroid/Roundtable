plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val releaseKeystoreFile = providers.environmentVariable("ROUNDTABLE_KEYSTORE_FILE").orNull
val releaseKeystorePassword = providers.environmentVariable("ROUNDTABLE_KEYSTORE_PASSWORD").orNull
val releaseKeyAlias = providers.environmentVariable("ROUNDTABLE_KEY_ALIAS").orNull
val releaseKeyPassword = providers.environmentVariable("ROUNDTABLE_KEY_PASSWORD").orNull
val releaseSigningKeys = listOf(
    releaseKeystoreFile,
    releaseKeystorePassword,
    releaseKeyAlias,
    releaseKeyPassword,
)
val releaseSigningSet = releaseSigningKeys.filter { !it.isNullOrBlank() }
if (releaseSigningSet.isNotEmpty() && releaseSigningSet.size != releaseSigningKeys.size) {
    throw GradleException(
        "Release signing needs all four variables: ROUNDTABLE_KEYSTORE_FILE, ROUNDTABLE_KEYSTORE_PASSWORD, " +
            "ROUNDTABLE_KEY_ALIAS and ROUNDTABLE_KEY_PASSWORD.",
    )
}
val releaseSigningConfigured = releaseSigningSet.size == releaseSigningKeys.size
if (releaseSigningConfigured && !rootProject.file(releaseKeystoreFile!!).isFile) {
    throw GradleException("ROUNDTABLE_KEYSTORE_FILE does not point to a file: $releaseKeystoreFile")
}

android {
    namespace = "com.shitdroid.roundtable"
    // Compose 1.13 requires compiling against API 37.1 or later; 37.2 is the current Android 17 QPR2 SDK.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.shitdroid.roundtable"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "0.3.0"
    }

    signingConfigs {
        if (releaseSigningConfigured) {
            create("release") {
                storeFile = rootProject.file(releaseKeystoreFile!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Without the four environment variables the release build stays unsigned.
            if (releaseSigningConfigured) {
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
    }
}

val webClientDir = rootProject.layout.projectDirectory.dir("web-client")
val webDistDir = webClientDir.dir("dist")
val generatedWebAssets = layout.buildDirectory.dir("generated/webAssets").get().asFile

// Copies the built guest web client into the APK assets.
// The web client keeps its own package.json and lockfile; this task only consumes its build output.
val syncWebAssets = tasks.register<Sync>("syncWebAssets") {
    from(webDistDir)
    into(File(generatedWebAssets, "web"))
    doFirst {
        check(webDistDir.file("index.html").asFile.isFile) {
            "web-client/dist/index.html is missing. Run 'npm ci && npm run build' in web-client before building the Android app."
        }
    }
}

// AGP 9 does not accept a Provider here. The path is fixed under build/ and filled by syncWebAssets.
android.sourceSets.getByName("main").assets.srcDir(generatedWebAssets)

tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(syncWebAssets)
}

dependencies {
    implementation(project(":core:protocol"))
    implementation(project(":server:ktor"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.zxing.core)
}
