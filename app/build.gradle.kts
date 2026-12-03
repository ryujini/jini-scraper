import org.gradle.api.tasks.testing.Test

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// 릴리스 서명: 로컬 빌드나 CI(GitHub Actions)가 SIGNING_KEY_FILE 로 키스토어 경로를
// 넘겨 주면 그 열쇠(지니 앱 공용 키)로 서명하고, 없으면 debug 열쇠로 서명합니다.
val signingKeyFile: File? = System.getenv("SIGNING_KEY_FILE")
    ?.let { File(it) }
    ?.takeIf { it.isFile }
val hasSigningKey = signingKeyFile != null

tasks.withType<Test>().configureEach {
    maxParallelForks = 1
    maxHeapSize = "512m"
    jvmArgs("-XX:ActiveProcessorCount=1", "-Xss1m")
}

android {
    namespace = "com.jinisoft.jiniscraper"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.jinisoft.jiniscraper"
        minSdk = 26
        targetSdk = 34
        versionCode = 6
        versionName = "1.3.0"

        // 앱이 스스로 새 버전을 확인하는 주소(공개 저장소의 최신 릴리스)
        buildConfigField(
            "String",
            "UPDATE_CHECK_URL",
            "\"https://api.github.com/repos/ryujini/jini-scraper/releases/latest\"",
        )
        buildConfigField(
            "String",
            "RELEASE_PAGE_URL",
            "\"https://github.com/ryujini/jini-scraper/releases/latest\"",
        )
    }

    signingConfigs {
        if (hasSigningKey) {
            create("release") {
                storeFile = signingKeyFile
                storePassword = System.getenv("SIGNING_STORE_PASS")
                keyAlias = System.getenv("SIGNING_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASS")
                storeType = if (signingKeyFile!!.name.endsWith(".jks")) "JKS" else "PKCS12"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = if (hasSigningKey) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    composeOptions {
        // Kotlin 1.9.24 와 짝이 맞는 Compose 컴파일러
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.2")

    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // 정적 스크래핑: HTTP + HTML 파싱 (Jsoup 은 순수 자바라 단위 테스트에서도 그대로 씁니다)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jsoup:jsoup:1.18.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.0")
}
