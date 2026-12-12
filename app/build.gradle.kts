plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val syncConfigOvpnAssets by tasks.registering(Copy::class) {
    from(rootProject.file("config")) {
        include("*.ovpn")
    }
    into(layout.buildDirectory.dir("generated/ovpnAssets/ovpn"))
}

android {
    namespace = "com.example.autoiprotator"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.autoiprotator"
        minSdk = 25
        targetSdk = 35
        versionCode = 2
        versionName = "3.0.0"

        val defaultWorkerUrl = ((project.findProperty("DEFAULT_WORKER_URL") as String?)
            ?: System.getenv("DEFAULT_WORKER_URL")
            ?: "")
            .trim()
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        val defaultWorkerToken = ((project.findProperty("DEFAULT_WORKER_TOKEN") as String?)
            ?: System.getenv("DEFAULT_WORKER_TOKEN")
            ?: "")
            .trim()
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        buildConfigField("String", "DEFAULT_WORKER_URL", "\"$defaultWorkerUrl\"")
        buildConfigField("String", "DEFAULT_WORKER_TOKEN", "\"$defaultWorkerToken\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    androidResources {
        noCompress += listOf("ovpn")
    }

    sourceSets {
        getByName("main") {
            assets.srcDir(layout.buildDirectory.dir("generated/ovpnAssets"))
        }
    }

    packaging {
        resources {
            excludes += listOf(
                "META-INF/LICENSE.md",
                "META-INF/LICENSE-notice.md",
                "META-INF/DEPENDENCIES"
            )
        }
        jniLibs {
            useLegacyPackaging = true
        }
    }

    signingConfigs {
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debugConfig")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

tasks.named("preBuild") {
    dependsOn(syncConfigOvpnAssets)
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation(platform("androidx.compose:compose-bom:2025.02.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Android Keystore-backed EncryptedSharedPreferences for OpenVPN credentials & secrets
    implementation("androidx.security:security-crypto:1.1.0")

    // Real OpenVPN 3 Native Engine (libovpn3.so + net.openvpn.ovpn3.ClientAPI_OpenVPNClient)
    implementation("io.github.tim06:openvpn:1.1.3")

    // Real WireGuard Native Tunnel Engine
    implementation("com.wireguard.android:tunnel:1.0.20260102")

    // Real Tor + tun2socks Native Routing Stack
    implementation("info.guardianproject:tor-android:0.4.8.16.1")
    implementation("com.ooimi.library:tun2socks:1.0.4")

    // CameraX + ML Kit Barcode Scanning for WireGuard QR config import
    implementation("androidx.camera:camera-core:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("androidx.camera:camera-mlkit-vision:1.4.2")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.3")

    testImplementation("junit:junit:4.13.2")
}
