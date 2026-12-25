// :domain 纯 Kotlin 模块，不依赖 Android 框架，便于单元测试
plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    api(project(":core:common"))
    implementation(libs.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
}
