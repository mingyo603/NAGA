import java.util.Properties

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.google.gms.google.services)
}

android {
    buildFeatures { buildConfig = true }
    namespace = "com.example.naga"

    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.example.naga"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Tmap API 키
        buildConfigField(
            "String",
            "TMAP_APP_KEY",
            "\"${localProps.getProperty("TMAP_APP_KEY", "")}\""
        )

        // Kakao API 키
        buildConfigField(
            "String",
            "KAKAO_REST_KEY",
            "\"${localProps.getProperty("KAKAO_REST_KEY", "")}\""
        )

        // Firebase Cloud Functions 에뮬레이터 주소
        buildConfigField(
            "String",
            "FUNCTIONS_EMULATOR_HOST",
            "\"${localProps.getProperty("FUNCTIONS_EMULATOR_HOST", "")}\""
        )

        buildConfigField(
            "String",
            "KAKAO_NATIVE_APP_KEY",
            "\"${localProps.getProperty("KAKAO_NATIVE_APP_KEY", "")}\""
        )
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
            // release 빌드에서는 local.properties 값과 관계없이 Functions 에뮬레이터를 쓰지 않음
            buildConfigField("String", "FUNCTIONS_EMULATOR_HOST", "\"\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.firebase.firestore)
    implementation(libs.material)
    implementation("com.kakao.maps.open:android:2.15.2")

    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)

    implementation(platform("com.google.firebase:firebase-bom:34.0.0"))
    implementation("com.google.firebase:firebase-messaging")   // FCM 푸시 알림
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-functions")   // 가입 신청 등 Cloud Functions 호출
    implementation("com.google.android.gms:play-services-location:21.3.0")    // GPS 읽기 (LocationTracker)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.auth)
    implementation(libs.firebase.messaging)

    implementation("androidx.webkit:webkit:1.12.1")
}
