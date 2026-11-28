import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val memoryBridgeProxyUrl = providers.gradleProperty("MEMORYBRIDGE_PROXY_URL")
    .orElse(providers.environmentVariable("MEMORYBRIDGE_PROXY_URL"))
    .orElse("http://127.0.0.1:8787")

// Tuas AI settings come from the gitignored local.properties so the key is never committed.
val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun localSetting(name: String, default: String = ""): String =
    (localProps.getProperty(name)?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable(name).orNull?.takeIf { it.isNotBlank() }
        ?: default).trim()
fun quoted(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.example.memorybridge"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.memorybridge"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        buildConfigField(
            "String",
            "MEMORYBRIDGE_PROXY_URL",
            "\"${memoryBridgeProxyUrl.get().replace("\\", "\\\\").replace("\"", "\\\"")}\""
        )

        buildConfigField("String", "TUAS_API_KEY", quoted(localSetting("TUAS_API_KEY")))
        buildConfigField("String", "TUAS_MODEL", quoted(localSetting("TUAS_MODEL", "deepseek-v4.1-flash")))
        buildConfigField(
            "String",
            "TUAS_ENDPOINT",
            quoted(localSetting("TUAS_ENDPOINT", "https://cloud.tuas.ai/v1/chat/completions"))
        )

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    // Official Material icons (replaces emoji used as interface icons).
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
