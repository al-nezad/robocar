import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// AbabilX webhook settings come from local.properties (not committed) or -P Gradle properties.
// Unset values stay as empty placeholders; the app then shows "webhook not configured" and sends nothing.
//   ababilx.webhookUrl=https://...           (required, https only)
//   ababilx.authType=none|bearer|header      (default none)
//   ababilx.authToken=...                    (required for bearer/header)
//   ababilx.authHeaderName=X-Api-Key         (header name for authType=header)
//   ababilx.deviceId=...                     (optional label sent as device_id)
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

fun config(key: String, default: String = ""): String =
    (providers.gradleProperty(key).orNull ?: localProps.getProperty(key) ?: default).trim()

fun String.asBuildConfigString(): String =
    "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.example.falldetector"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.falldetector"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.1"

        buildConfigField("String", "ABABILX_WEBHOOK_URL", config("ababilx.webhookUrl").asBuildConfigString())
        buildConfigField("String", "ABABILX_AUTH_TYPE", config("ababilx.authType", "none").asBuildConfigString())
        buildConfigField("String", "ABABILX_AUTH_TOKEN", config("ababilx.authToken").asBuildConfigString())
        buildConfigField(
            "String",
            "ABABILX_AUTH_HEADER_NAME",
            config("ababilx.authHeaderName", "Authorization").asBuildConfigString(),
        )
        buildConfigField("String", "ABABILX_DEVICE_ID", config("ababilx.deviceId").asBuildConfigString())
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    debugImplementation(libs.androidx.ui.tooling)

    testImplementation(libs.junit)
    // Real org.json for JVM unit tests (android.jar only ships stubs).
    testImplementation(libs.org.json)
}
