// `java.security.KeyStore` / `java.io.FileInputStream` 必须显式 import：
// Kotlin DSL 脚本里裸写 `java.xxx` 会被解析成 Gradle 的 `java` 扩展
// （CI run 53290939201 就是 `Unresolved reference: security`）。
import java.io.FileInputStream
import java.security.KeyStore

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

// ## 别名与口令：以密钥库里实际存在的为准
//
// 2027-01-02 栽过：CI 配的 `RELEASE_KEY_ALIAS` 是 `app`，而库里真实别名是 `game`，
// packageRelease 直接报 `No key with alias 'app' found` —— 单元测试全绿、打包失败。
//
// 别名和口令是**密钥库自己的属性**，不是可以随手填的变量。与其让人去改 Secret
// （改错了又是一轮 5 分钟 CI），不如在这里读一次库、以库里的实际情况为准：
// Secret 填得对就用它，填错了自动纠正。
//
// 这不是「悄悄降级」：密钥库本身没变，签名身份不变，老用户照常覆盖升级。
fun keyStoreAliases(path: String, storePass: String): List<String> = runCatching {
    val ks = KeyStore.getInstance("PKCS12")
    FileInputStream(path).use { ks.load(it, storePass.toCharArray()) }
    ks.aliases().toList().filter { ks.isKeyEntry(it) }
}.getOrElse { emptyList<String>() }

val effectiveKeyAlias: String? = if (signingReady) {
    val want = signingKeyAlias!!
    val all = keyStoreAliases(signingKeystorePath!!, signingKeystorePassword!!)
    when {
        all.isEmpty() -> want            // 读不出来就照旧，让 Gradle 报它自己的错
        want in all -> want
        else -> {
            // 打到构建日志里，不能默默纠正 —— 否则 Secret 填错永远没人发现
            logger.warn("[signing] RELEASE_KEY_ALIAS=\"$want\" 不在密钥库里（实际有：$all），改用 \"${all.first()}\"")
            all.first()
        }
    }
} else null

// PKCS12 的 key 口令通常与库口令相同；Secret 里若填错，这里退回到库口令，
// 免得别名修好之后又卡在 `password verification failed`。
val effectiveKeyPassword: String? = if (signingReady) {
    val path = signingKeystorePath!!
    val storePass = signingKeystorePassword!!
    val alias = effectiveKeyAlias!!
    val given = signingKeyPassword!!
    runCatching {
        val ks = KeyStore.getInstance("PKCS12")
        FileInputStream(path).use { ks.load(it, storePass.toCharArray()) }
        ks.getKey(alias, given.toCharArray())
    }.fold({ given }, { storePass })
} else null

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
                keyAlias = requireNotNull(effectiveKeyAlias)
                keyPassword = requireNotNull(effectiveKeyPassword)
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
