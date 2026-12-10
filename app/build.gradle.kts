plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.huinian.ideacapture"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.huinian.ideacapture"
        minSdk = 24
        targetSdk = 35
        versionCode = 2
        versionName = "2.1"
    }

    signingConfigs {
        create("release") {
            // 固定签名密钥随仓库提交，保证每次构建签名一致 —— 可覆盖安装、旧数据不丢
            storeFile = file("linzhizhi-release.p12")
            storePassword = "lzz2026fixed"
            keyAlias = "linzhizhi"
            keyPassword = "lzz2026fixed"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.dynamicanimation:dynamicanimation:1.1.0")
}
