plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.qr2017.game"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.qr2017.game"
        minSdk = 23
        targetSdk = 34
        versionCode = 38
        versionName = "0.1.37"
    }

    // 只发 debug 包：用 CI 现生成的 ~/.android/debug.keystore。
    // 正式签名等真要上架再说 —— 不要把一个私钥提交进仓库。
    buildTypes {
        getByName("debug") { isMinifyEnabled = false }
        getByName("release") { isMinifyEnabled = false }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    testOptions { unitTests.isReturnDefaultValues = true }

    // 失败的断言必须把「期望 vs 实际」打到控制台，否则只能一轮一轮猜。
    tasks.withType<Test>().configureEach {
        testLogging {
            events("failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            showStackTraces = false
            showExceptions = true
            showCauses = true
        }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
}
