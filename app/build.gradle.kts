plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// ## 签名：密钥不随仓库走，由 CI 从 Secrets 注入
//
// p12 与密码都不入库（公开仓库里放私钥等于把签名权交给所有人）。
// CI 在构建前把 `RELEASE_KEYSTORE_BASE64` 还原成文件，并导出四个环境变量：
//   RELEASE_KEYSTORE_PATH / RELEASE_KEYSTORE_PASSWORD / RELEASE_KEY_ALIAS / RELEASE_KEY_PASSWORD
// 本地缺这些变量时 release 任务直接报错，而不是悄悄产出 debug 签名的包
// （那种失败没人会发现，用户只会看到每个版本都装不上、必须卸载重装）。
val signingKeystorePath = providers.environmentVariable("RELEASE_KEYSTORE_PATH").orNull
val signingKeystorePassword = providers.environmentVariable("RELEASE_KEYSTORE_PASSWORD").orNull
val signingKeyAlias = providers.environmentVariable("RELEASE_KEY_ALIAS").orNull
val signingKeyPassword = providers.environmentVariable("RELEASE_KEY_PASSWORD").orNull
val signingReady = listOf(signingKeystorePath, signingKeystorePassword, signingKeyAlias, signingKeyPassword)
    .all { !it.isNullOrBlank() }
val releaseBuildRequested = gradle.startParameter.taskNames.any { it.contains("release", ignoreCase = true) }
if (releaseBuildRequested && !signingReady) {
    error("Release 构建需要 RELEASE_KEYSTORE_PATH / RELEASE_KEYSTORE_PASSWORD / RELEASE_KEY_ALIAS / RELEASE_KEY_PASSWORD（CI 由 Secrets 注入）")
}

android {
    namespace = "com.qr2017.game"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.qr2017.game"
        minSdk = 23
        targetSdk = 34
        versionCode = 111
        versionName = "0.2.61"
    }

    // 签名：只在 CI 注入密钥时才创建，密钥与密码都来自 Secrets。
    //
    // **换掉密钥 = 换 App 身份**：Android 只允许同签名覆盖安装，
    // 换钥后所有老用户必须卸载重装、应用数据全丢。
    signingConfigs {
        if (signingReady) {
            create("app") {
                storeFile = file(requireNotNull(signingKeystorePath))
                storeType = "PKCS12"
                storePassword = requireNotNull(signingKeystorePassword)
                keyAlias = requireNotNull(signingKeyAlias)
                keyPassword = requireNotNull(signingKeyPassword)
            }
        }
    }


    // debug 和 release 签同一把钥匙。
    //
    // 原来的问题是：CI 每次都是全新 runner，`~/.android/debug.keystore` 每轮
    // 现生成、每轮都不一样 —— 于是每个新包都装不上去，必须卸载重装。
    // 固定签名之后，同一个包可以一路覆盖升级。
    // 保留 debug 变体是有意的：它 `debuggable=true`，抓 logcat 方便。
    buildTypes {
        getByName("debug") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("app")
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("app")
        }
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
