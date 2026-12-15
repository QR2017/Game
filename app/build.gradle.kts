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
        versionCode = 107
        versionName = "0.2.57"
    }

    // ## 签名（0.1.39）
    //
    // 签名库放在 `signing/game-release.p12`，**跟仓库一起走**，密码也写在下面。
    // 这是有意的取舍，不是疏忽：
    //   - 仓库是私有的，能读代码的人本来就能改代码，拿走签名库也只是同一权限级别；
    //   - 不用 GitHub Secrets，是因为创建 Secret 需要 `admin` 权限的 token，
    //     而 CI 里只有 `GITHUB_TOKEN`（读不了 Secrets 管理接口），
    //     换成每次手工去网页配一遍，迟早会漏配、然后构建悄悄退回未签名。
    //
    // **换掉这个文件 = 换 App 身份**：Android 只允许同签名的包覆盖安装，
    // 换了签名，所有老用户必须卸载重装，而且应用数据全丢。
    // 所以这个文件一旦发出去就不能再动，别随手动。
    signingConfigs {
        create("app") {
            storeFile = file("../signing/game-release.p12")
            storeType = "PKCS12"
            storePassword = "game-release-2026"
            keyAlias = "game"
            keyPassword = "game-release-2026"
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
            signingConfig = signingConfigs.getByName("app")
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("app")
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
