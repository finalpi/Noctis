import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val localKeystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) {
        file.inputStream().use { load(it) }
    }
}

val releaseStoreFile = System.getenv("NOCTIS_KEYSTORE_PATH")
    ?.takeIf { it.isNotBlank() }
    ?: localKeystoreProps.getProperty("storeFile")?.takeIf { it.isNotBlank() }
val releaseStorePassword = System.getenv("NOCTIS_KEYSTORE_PASSWORD")
    ?.takeIf { it.isNotBlank() }
    ?: localKeystoreProps.getProperty("storePassword")?.takeIf { it.isNotBlank() }
val releaseKeyAlias = System.getenv("NOCTIS_KEY_ALIAS")
    ?.takeIf { it.isNotBlank() }
    ?: localKeystoreProps.getProperty("keyAlias")?.takeIf { it.isNotBlank() }
val releaseKeyPassword = System.getenv("NOCTIS_KEY_PASSWORD")
    ?.takeIf { it.isNotBlank() }
    ?: localKeystoreProps.getProperty("keyPassword")?.takeIf { it.isNotBlank() }

val hasReleaseSigning = !releaseStoreFile.isNullOrBlank() &&
    file(releaseStoreFile).isFile &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()

android {
    namespace = "io.github.noctis"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.noctis"
        minSdk = 31
        targetSdk = 36
        versionCode = 160
        versionName = "0.1.60"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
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

    sourceSets {
        getByName("main") {
            assets.directories.add("build/generated/proxyAssets")
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("io.github.libxposed:service:102.0.0")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.10.1")

    implementation(platform("androidx.compose:compose-bom:2025.03.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

val syncProxyStubAsset = tasks.register<Copy>("syncProxyStubAsset") {
    dependsOn(":proxy-stub:assembleRelease")
    from(project(":proxy-stub").layout.buildDirectory.file("outputs/apk/release/proxy-stub-release-unsigned.apk"))
    into(layout.buildDirectory.dir("generated/proxyAssets"))
    rename { "proxy_stub_template.apk" }
}

tasks.matching {
    it.name == "preBuild" ||
        it.name.contains("Assets") ||
        it.name.contains("Lint") ||
        it.name == "testDebugUnitTest"
}.configureEach {
    dependsOn(syncProxyStubAsset)
}
