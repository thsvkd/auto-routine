plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.thsvkd.commute"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.thsvkd.commute"
        minSdk = 30
        targetSdk = 36
        versionCode = 2
        versionName = "0.1.1"
    }

    // 서명 자격 증명은 저장소가 아니라 Doppler 에 두고 scripts/release-play.sh 가 빌드 때만 넘긴다.
    val keystorePath = providers.gradleProperty("COMMUTE_KEYSTORE").orNull
    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = providers.gradleProperty("COMMUTE_KEYSTORE_PASSWORD").get()
                keyAlias = providers.gradleProperty("COMMUTE_KEY_ALIAS").get()
                keyPassword = providers.gradleProperty("COMMUTE_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.play.services.location)
    testImplementation(libs.junit)
}
