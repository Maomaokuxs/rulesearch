import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties
import java.io.FileInputStream

// 构建编号：git 短提交号自动埋入，公告可按构建精准锁定坏包
val buildId: String = try {
    val proc = ProcessBuilder("git", "rev-parse", "--short=7", "HEAD")
        .directory(rootDir.resolve("..")).redirectErrorStream(true).start()
    val out = proc.inputStream.bufferedReader().readText().trim()
    if (proc.waitFor() == 0 && out.isNotBlank()) out else "unknown"
} catch (e: Exception) { "unknown" }

// 正式签名配置：android/keystore.properties（不进 git），缺失时回退 debug 签名
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) FileInputStream(f).use { load(it) }
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.chaquo.python")
}

android {
    namespace = "com.rulesearch.app"
    // Miuix v0.9.4 要求 compileSdk 37+（AAR metadata 校验）；API 37 的 platform 目录叫 android-37.0，
    // 故用 release/minorApiLevel 写法
    compileSdk {
        version = release(37) {
            minorApiLevel = 0
        }
    }

    defaultConfig {
        applicationId = "com.rulesearch.app"
        minSdk = 26 // Chaquopy 17 要求 minSdk >= 24；26 起可用自适应图标
        targetSdk = 37
        versionCode = 10
        versionName = "0.3.1"
        buildConfigField("String", "BUILD_ID", "\"$buildId\"")

        ndk {
            // Python 3.13 只支持 arm64-v8a / x86_64；真机只留 arm64 构建最快
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        if (keystoreProps.getProperty("storeFile") != null) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 正式签名（keystore.properties 存在时）；缺失回退 debug 以便他人构建
            signingConfig = signingConfigs.findByName("release")
                ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

chaquopy {
    defaultConfig {
        version = "3.13"
        // 构建机需要 Python 3.13（主版本必须一致），见 ../gradle.properties 说明
        // buildPython("/path/to/python3.13")
        pip {
            install("requests")
            install("beautifulsoup4")
            install("pyyaml")
        }
    }
}

// 把仓库根目录的 engine/ 同步进 Chaquopy 的 python 源码目录。
// 规则不再打包：APK 默认零规则，用户从规则商店自己挑着装（写进 filesDir/rules）。
// 每次构建前自动执行，生成的 src/main/python 不进版本库。
val syncPython by tasks.registering(Sync::class) {
    from(rootDir.resolve("../engine")) { into("engine") }
    from("src/python-src")
    into("src/main/python")
}
tasks.named("preBuild") { dependsOn(syncPython) }

// Chaquopy 的 merge*PythonSources 任务消费 src/main/python（syncPython 的输出），
// Gradle 9.8 严格校验要求显式声明依赖，否则报 implicit dependency 错误。
afterEvaluate {
    tasks.matching { it.name.matches(Regex("merge.*PythonSources")) }.configureEach {
        dependsOn(syncPython)
    }
}

dependencies {
    // Miuix：版本号由 composite build 的 dependencySubstitution 提供
    implementation("top.yukonga.miuix.kmp:miuix-ui")
    implementation("top.yukonga.miuix.kmp:miuix-icons")
    implementation("top.yukonga.miuix.kmp:miuix-preference")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.animation:animation")

    // Haze：背景模糊（毛玻璃），Miuix 悬浮胶囊底栏用
    implementation("dev.chrisbanes.haze:haze:2.2.0")
    implementation("dev.chrisbanes.haze:haze-blur:2.2.0")

    // Backdrop：液态玻璃（折射/色散/饱和度），Miuix 悬浮胶囊底栏 LIQUID 模式用
    implementation("io.github.kyant0:backdrop:2.0.1")
}
