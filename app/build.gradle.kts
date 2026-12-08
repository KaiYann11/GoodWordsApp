import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

// 서명 정보는 저장소에 두지 않는다. keystore.properties가 없으면 릴리스는 서명 없이 빌드된다.
// (keystore.properties.example 참고)
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { stream -> load(stream) }
    }
}

android {
    namespace = "com.codex.appgoodwords"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.codex.appgoodwords"
        minSdk = 26
        targetSdk = 35
        versionCode = 54
        versionName = "1.33.7"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            create("release") {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // 서명 정보가 없으면 null이 되어 서명되지 않은 APK가 나온다.
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")

    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    // 앱 잠금은 기기에 이미 있는 잠금(지문·PIN)을 빌려 씁니다. 우리가 비밀번호를 따로 보관하지 않습니다.
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.0")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.glance:glance-appwidget:1.1.0")
    implementation("androidx.glance:glance-material3:1.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jsoup:jsoup:1.18.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    // 하루 걸음 수 읽기(사용자가 정함, 2026-11-07). 1.1.0 정식판은 AGP 8.9.1·compileSdk 36·Kotlin 2를 요구해
    // 지금 도구로 쓸 수 있는 마지막 판입니다(AGENTS.md "조용히 망가지는 것들").
    implementation("androidx.health.connect:connect-client:1.1.0-alpha12")
    implementation("com.google.android.material:material:1.12.0")
    // 책 사진의 글자를 휴대폰 안에서 읽습니다(사용자가 정함, 2026-12-01). 모델을 앱에 넣으면 APK가 28MB → 73MB라,
    // Play 서비스가 한 번 받아 두는 모델을 씁니다(사용자가 고름). 받은 뒤에는 인터넷 없이 휴대폰에서 읽습니다.
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-korean:16.0.1")
    // 모델 받기를 직접 청하는 ModuleInstall(18.2.0부터).
    implementation("com.google.android.gms:play-services-base:18.5.0")

    ksp("androidx.room:room-compiler:2.6.1")

    testImplementation("junit:junit:4.13.2")
    // AppDataJson이 org.json을 쓰는데 JVM 유닛 테스트에 붙는 android.jar은 메서드가 예외만 던지는
    // 스텁이라, 실제 구현을 클래스패스에 넣어야 동기화 포맷을 그대로 검증할 수 있다.
    testImplementation("org.json:json:20240303")
    // Glance 테스트 하네스는 실제 android.os.Bundle이 필요해 JVM 스텁에서는 못 돌린다.
    androidTestImplementation("androidx.glance:glance-appwidget-testing:1.1.0")
    androidTestImplementation("androidx.work:work-testing:2.9.1")
    // Health Connect가 Guava를 런타임으로만 끌고 오면서 WorkManager의 listenablefuture를 빈 판(9999.0-empty)으로 바꿔
    // 놓습니다. 그러면 계측 시험이 ListenableFuture(`Operation.result`·`getWorkInfos…().get()`)를 컴파일 때 보지 못합니다.
    androidTestImplementation("com.google.guava:guava:31.1-android")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

