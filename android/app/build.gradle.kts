plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.freelist.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.freelist.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 62
        versionName = "0.2.0beta1"
    }

    signingConfigs {
        // 项目固定签名（仓库内置公开密钥，供 debug 与 release 共用）：
        // 保证 GitHub Actions 与后续正式版的 APK 签名一致，可直接覆盖安装升级且不丢数据。
        // 如需上架应用商店，请替换为你自己的私有发布签名。
        create("stable") {
            storeFile = rootProject.file("keystore/freelist.jks")
            storePassword = "freelisten"
            keyAlias = "freelist"
            keyPassword = "freelisten"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("stable")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        release {
            signingConfig = signingConfigs.getByName("stable")
            isMinifyEnabled = true
            isShrinkResources = true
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
}

dependencies {
    // 内部模块
    implementation(project(":domain"))
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(project(":core:database"))
    implementation(project(":core:player"))
    implementation(project(":data"))
    implementation(project(":feature:home"))
    implementation(project(":feature:library"))
    implementation(project(":feature:discover"))
    implementation(project(":feature:profile"))
    implementation(project(":feature:player"))

    // AndroidX
    implementation(libs.androidx.core.ktx)

    // Compose
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.activity)
    implementation(libs.compose.navigation)
    implementation(libs.material.icons.extended)

    // DI
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)

    // 媒体
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)

    // 网络 / 序列化
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)

    // 图片
    implementation(libs.coil.compose)

    // 异步
    implementation(libs.coroutines.core)
    implementation(libs.coroutines.android)

    // 日志
    implementation(libs.timber)

}
