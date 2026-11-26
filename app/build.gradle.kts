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
        buildConfigField("String", "TMAP_APP_KEY", "\"${localProps.getProperty("TMAP_APP_KEY", "")}\"")
        // 비어 있으면 실제 Cloud Functions, 값이 있으면 그 주소의 Functions 에뮬레이터 사용 (local.properties)
        buildConfigField("String", "FUNCTIONS_EMULATOR_HOST", "\"${localProps.getProperty("FUNCTIONS_EMULATOR_HOST", "")}\"")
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
}

dependencies {
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.firebase.firestore)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
    implementation(platform("com.google.firebase:firebase-bom:34.0.0"))
    implementation("com.google.firebase:firebase-messaging")   // FCM 푸시 알림
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-functions")   // 가입 신청 등 Cloud Functions 호출
    implementation("com.google.android.gms:play-services-location:21.3.0")    // GPS 읽기 (LocationTracker)
}