import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/** 백엔드 주소 (폰 앱과 같은 값). local.properties 의 api.baseUrl 로 바꿀 수 있다. 없으면 개발 서버 */
val apiBaseUrl: String = Properties().run {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
    getProperty("api.baseUrl")?.trim()?.takeIf { it.isNotEmpty() }
}?.let { if (it.endsWith("/")) it else "$it/" } ?: "http://15.164.149.159:8080/"

android {
    namespace = "com.example.capstone.wear"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        // 폰 앱과 같은 applicationId 여야 Wearable Data Layer 로 서로 통신할 수 있음
        applicationId = "com.example.capstone"
        minSdk = 30 // Wear OS 3 (갤럭시 워치4 이상)
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        // 워치가 생체신호를 서버로 직접 보냄 (POST api/v1/sensor-batches)
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
    }

    buildTypes {
        release {
            optimization {
                enable = false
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
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    // 폰 ↔ 워치 통신 (Wearable Data Layer)
    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.play.services)
    // 갤럭시 워치 생체신호(PPG·피부전도·심박) — Samsung Health Sensor SDK. libs/README.md 참고
    implementation(files("libs/samsung-health-sensor-api.aar"))
    debugImplementation(libs.androidx.compose.ui.tooling)
}
