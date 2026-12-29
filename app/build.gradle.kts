import java.util.Properties

println("::add-matcher::ci/kotlin-matcher.json")

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    addTestListener(object : org.gradle.api.tasks.testing.TestListener {
        override fun beforeSuite(desc: org.gradle.api.tasks.testing.TestDescriptor) {}
        override fun afterSuite(desc: org.gradle.api.tasks.testing.TestDescriptor, result: org.gradle.api.tasks.testing.TestResult) {}
        override fun beforeTest(desc: org.gradle.api.tasks.testing.TestDescriptor) {}
        override fun afterTest(desc: org.gradle.api.tasks.testing.TestDescriptor, result: org.gradle.api.tasks.testing.TestResult) {
            if (result.resultType == org.gradle.api.tasks.testing.TestResult.ResultType.FAILURE) {
                val msg = "FAILED_TEST " + desc.className + " " + desc.name + " :: " + result.exception.toString()
                println("::error::" + msg.replace("%", "%25").replace("\n", "%0A").replace("\r", "%0D"))
                System.getenv("GITHUB_STEP_SUMMARY")?.let { path ->
                    runCatching { java.io.File(path).appendText("FAILED_TEST " + desc.className + " " + desc.name + " :: " + result.exception.toString() + "\n\n") }
                }
            }
        }
    })
}







plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}





// Compose 语义补丁只适配 Compose 1.12.0-rc01；Miuix 0.9.5-beta03 需要 Compose 1.13，默认关闭。
// 需要时以 -Peta.composeSemanticsPatch=true 显式开启（届时补丁须先按 1.13 重写）。
val composeSemanticsPatchEnabled = providers.gradleProperty("eta.composeSemanticsPatch").orNull == "true"
if (composeSemanticsPatchEnabled) apply(plugin = "eta.compose-semantics-cache")

val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) file.inputStream().use(::load)
}

fun signingValue(envName: String, propertyName: String): String? =
    System.getenv(envName)?.takeIf { it.isNotBlank() }
        ?: keystoreProperties.getProperty(propertyName)?.takeIf { it.isNotBlank() }

val releaseStoreFile = signingValue("ETA_RELEASE_STORE_FILE", "storeFile")
val releaseStorePassword = signingValue("ETA_RELEASE_STORE_PASSWORD", "storePassword")
val releaseKeyAlias = signingValue("ETA_RELEASE_KEY_ALIAS", "keyAlias")
val releaseKeyPassword = signingValue("ETA_RELEASE_KEY_PASSWORD", "keyPassword")
val hasReleaseSigning = listOf(
    releaseStoreFile,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword,
).all { !it.isNullOrBlank() }

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

android {
    namespace = "io.github.mangi.eta"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    ndkVersion = libs.versions.ndk.get()

    defaultConfig {
        applicationId = "io.github.mangi.eta"
        minSdk = 34
        targetSdk = 36
        // versionCode 规则：yyyyMMdd + 两位当日序号（01 起），发版时随 versionName 一起手动递增。
        versionCode = 2026112702
        versionName = "5.4.4"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        val diagnosticSha = System.getenv("GITHUB_SHA")?.takeIf { it.matches(Regex("[0-9a-fA-F]{40}")) } ?: "unknown"
        buildConfigField("String", "GIT_SHA", "\"$diagnosticSha\"")
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(requireNotNull(releaseStoreFile))
                storePassword = requireNotNull(releaseStorePassword)
                keyAlias = requireNotNull(releaseKeyAlias)
                keyPassword = requireNotNull(releaseKeyPassword)
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            isPseudoLocalesEnabled = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        release {
            signingConfig = when {
                System.getenv("ETA_DISABLE_RELEASE_SIGNING") == "true" -> signingConfigs.getByName("debug")
                hasReleaseSigning -> signingConfigs.getByName("release")
                else -> signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_25
        targetCompatibility = JavaVersion.VERSION_25
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    androidResources {
        localeFilters += listOf("en", "b+zh+Hans", "b+zh+Hant")
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
            keepDebugSymbols += setOf("**/libproot_exec.so", "**/libproot_loader.so", "**/libeta_pty.so")
        }
        resources {
            // 合并 Xposed 模块声明，避免 release 裁剪后模块入口失效
            merges += "META-INF/xposed/*"
            // 仅排除会引发打包冲突的签名/版本元数据，避免误伤 Compose 资源
            excludes += "META-INF/*.kotlin_module"
            excludes += "META-INF/INDEX.LIST"
            excludes += "META-INF/io.netty.versions.properties"
            // 运行期不读取的库内资源：commons-codec 的人名语音规则、仅完整 kotlin-reflect 使用的内建元数据、协程调试探针
            excludes += "org/apache/commons/codec/language/**"
            excludes += "kotlin/**.kotlin_builtins"
            excludes += "DebugProbesKt.bin"
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

// CI must identify the last started test even if the worker never finishes a report.
if (providers.environmentVariable("GITHUB_ACTIONS").orNull == "true") {
    tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
        // GitHub Actions shared IPs frequently hit Maven Central HTTP 429 when Robolectric fetches android-all jars;
        // use Google's official Maven Central mirror instead.
        systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        testLogging {
            events("started", "passed", "skipped", "failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            showStandardStreams = false
        }
    }
}

// Keep compiler function slices available in the signed release diagnostic capture.
composeCompiler {
    includeTraceMarkers = true
}

dependencies {
    implementation("org.jsoup:jsoup:1.24.1")
    implementation(libs.commons.compress)
    implementation(libs.xz)
    compileOnly(libs.libxposed.api)
    // UI 侧 RemotePreferences 写入桥：通过 XposedService 将配置提交到 LSPosed 数据库；
    // Hook 侧用 XposedInterface.getRemotePreferences 读取当前进程持有的配置缓存。
    implementation(libs.libxposed.service)
    implementation(libs.miuix.ui)
    implementation(libs.miuix.blur)
    implementation(libs.miuix.glass)
    implementation(libs.miuix.glass.icons)
    implementation(libs.miuix.material)
    implementation(libs.miuix.nav)
    implementation(libs.miuix.preference)
    implementation(libs.coui.eta)
    implementation(libs.coui.eta.icons)
    implementation(libs.material.icons.extended)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.text.recognition.chinese)
    implementation(libs.androidx.navigationevent)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.activity.compose)
    implementation(libs.markdown.renderer)
    implementation(libs.markdown.renderer.m3)
    // markdown-renderer-m3 将 material3 作为 compileOnly，需显式引入以满足运行时依赖
    implementation(libs.material3)
    implementation(libs.hidden.api.bypass)

    // DataStore：Provider / Model 结构化 JSON 与当前选中 ID 等键值
    implementation(libs.datastore.preferences)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // OkHttp：替代 HttpURLConnection，支持 SSE
    implementation(libs.okhttp)
    implementation(libs.okhttp.sse)

    // Kotlinx Serialization：Provider 设置与运行时配置 JSON
    implementation(libs.kotlinx.serialization.json)

    // Coroutines：显式引入，避免依赖传递版本不确定
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.room.testing)
    testImplementation(libs.robolectric)
    // Match the Compose UI supplied by miuix 0.9.5-beta03 (Compose 1.13.0-rc01); selection needs real gesture coverage.
    testImplementation("androidx.compose.ui:ui-test-junit4:1.13.0-rc01")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.13.0-rc01")
}

// Pin and verify the small JNI runtime; speech model is opt-in at runtime, never bundled.
val speechJniDir = layout.buildDirectory.dir("generated/speech/jniLibs")
val prepareSpeechRuntime by tasks.registering(Exec::class) {
    inputs.file(rootProject.file("scripts/prepare-speech-runtime.py"))
    outputs.dir(speechJniDir)
    commandLine("python3", rootProject.file("scripts/prepare-speech-runtime.py").absolutePath,
        speechJniDir.get().asFile.absolutePath)
}
android.sourceSets.getByName("main").jniLibs.srcDir(speechJniDir.get().asFile)
tasks.named("preBuild").configure { dependsOn(prepareSpeechRuntime) }

// 补丁关闭时，依赖补丁注入类的等价性测试无法运行，一并排除。
tasks.withType<Test>().configureEach {
    if (!composeSemanticsPatchEnabled) {
        exclude(
            "**/ComposeSemanticsSortEquivalenceTest*",
            "**/ComposeTransparencyEquivalenceTest*",
            "**/ComposeTraversalFocusEquivalenceTest*",
        )
    }
}
