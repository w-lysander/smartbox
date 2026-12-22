plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.smartwardrobe.app"
    compileSdk = 35
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "com.smartwardrobe.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 28
        versionName = "1.18.3"
        manifestPlaceholders["appLabel"] = "拾衣"

        // 端侧推理只保留手机常用的两种 ABI
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_static")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        create("release") {
            // 签名库放在工程目录之外：构建环境的文件同步会改写工程内的二进制文件
            storeFile = file("/workspace/.signing/smart-wardrobe.jks")
            storePassword = "wardrobe123"
            keyAlias = "smartwardrobe"
            keyPassword = "wardrobe123"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            versionNameSuffix = "-debug"
        }
    }

    flavorDimensions += "data"
    productFlavors {
        // 正式版：无模拟数据、无后缀包名，可直接作为商店发行包
        create("official") {
            dimension = "data"
            manifestPlaceholders["appLabel"] = "拾衣"
            buildConfigField("boolean", "SEED_DEMO", "false")
        }
        // 带模拟数据的演示版，独立包名，可与空白版同时安装
        create("demo") {
            dimension = "data"
            applicationIdSuffix = ".demo"
            versionNameSuffix = "-demo"
            manifestPlaceholders["appLabel"] = "拾衣·演示"
            buildConfigField("boolean", "SEED_DEMO", "true")
        }
        // 空白版：独立包名，首次启动衣橱为空，可与演示版、旧版本共存
        create("clean") {
            dimension = "data"
            applicationIdSuffix = ".clean"
            manifestPlaceholders["appLabel"] = "拾衣·空白"
            buildConfigField("boolean", "SEED_DEMO", "false")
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
        viewBinding = true
        buildConfig = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
