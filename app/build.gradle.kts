plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.autonavi.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.sangjun.deliverynavi"
        minSdk = 26
        targetSdk = 34
        versionCode = 12
        versionName = "3.2"
    }
    // 고정 서명키: 업데이트 설치가 되고, 카카오 키 해시도 바뀌지 않음
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
            enableV1Signing = true
            enableV2Signing = true
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // 카카오내비 연동용 (카카오 개발자 네이티브 앱 키 필요)
    implementation("com.kakao.sdk:v2-navi:2.20.1")
}
