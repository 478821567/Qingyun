import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("io.gitlab.arturbosch.detekt")
}

android {
    namespace = "com.myhongguo.android"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.myhongguo.android"
        minSdk = 26
        targetSdk = 36
        versionCode = providers.gradleProperty("appVersionCode").orElse("1001").get().toInt()
        versionName = providers.gradleProperty("appVersionName").orElse("8.8.8").get()
        buildConfigField("String", "UPDATE_REPOSITORY", "\"478821567/Qingyun\"")
        buildConfigField("String", "UPDATE_MANIFEST_URL", "\"https://github.com/478821567/Qingyun/releases/download/ci-latest/update.json\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // 只保留中文资源：Media3、Compose、Coil 等库自带的几十种语言字符串会被全量塞进 APK，
        // 而这个 App 的界面只有中文。裁掉后安装包与 dex 之外的资源体积都能明显降下来。
        resourceConfigurations += listOf("zh")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        resources.excludes += "META-INF/*.kotlin_module"
        resources.excludes += "META-INF/DEPENDENCIES"
        resources.excludes += "META-INF/LICENSE*"
        resources.excludes += "META-INF/NOTICE*"
        resources.excludes += "META-INF/versions/9/previous-compilation-data.bin"
    }
    testOptions { unitTests.isReturnDefaultValues = true }
    lint {
        // 错误级 lint 已清零，改为阻断构建，避免再退回历史状态；噪声规则仍按需 disable。
        abortOnError = true
        warningsAsErrors = false
        disable += setOf(
            "GradleDependency",
            "AndroidGradlePluginVersion",
            "NewerVersionAvailable",
            "MissingTranslation",
            "UnusedResources",
            "ObsoleteLintCustomCheck",
        )
    }
}

/**
 * 打包时把两条上游此刻的最新版本写进 APK。
 * App 侧用这份快照当基线，和上游最新标记不同就提示“已更新”，
 * 与用户是否点过 Actions 无关，也不会因为点了没构建而丢掉提示。
 * 取不到网络时写空值，等于这份包没有基线，不做提示。
 */
abstract class StampUpstreamSnapshotTask : DefaultTask() {
    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    /** 仓库内固定的上游快照：存在即直接使用，构建不再依赖网络，产物可复现。 */
    @get:InputFile
    @get:Optional
    abstract val pinnedSnapshot: RegularFileProperty

    /** 只有显式传 -PrefreshUpstreamSnapshot=true 才会联网刷新并回写固定快照。 */
    @get:Input
    abstract val refresh: Property<Boolean>

    @TaskAction
    fun stamp() {
        val outFile = File(outputDirectory.get().asFile, "upstream_snapshot.properties")
        outFile.parentFile.mkdirs()
        val pinned = pinnedSnapshot.orNull?.asFile
        if (!refresh.get() && pinned != null && pinned.isFile) {
            pinned.copyTo(outFile, overwrite = true)
            logger.lifecycle("upstream snapshot pinned: ${pinned.readText().trim().replace("\n", " ")}")
            return
        }

        fun fetch(url: String): String = runCatching {
            val conn = URI(url).toURL().openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "qingyun-build")
            try {
                conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }.getOrDefault("")

        fun field(json: String, key: String): String =
            Regex("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").find(json)?.groupValues?.get(1).orEmpty()

        // 版本号统一成 vX.Y.Z；纯提交号只留前 8 位，与 App 侧取值规则保持一致。
        fun stamp(raw: String): String {
            if (raw.isEmpty()) return ""
            if (Regex("^[0-9a-f]{40}$").matches(raw)) return raw.take(8)
            val ver = Regex("""\d+(?:\.\d+){1,3}""").findAll(raw).lastOrNull()?.value
            return if (ver != null) "v$ver" else raw.take(24)
        }

        val ooiua = stamp(field(fetch("https://api.github.com/repos/OOIUA/hongguo-android/releases/latest"), "tag_name"))
        var n3raw = field(fetch("https://api.github.com/repos/N3urda/hongguoTV/releases/latest"), "tag_name")
        if (n3raw.isEmpty()) n3raw = field(fetch("https://api.github.com/repos/N3urda/hongguoTV/tags?per_page=1"), "name")
        if (n3raw.isEmpty()) n3raw = field(fetch("https://api.github.com/repos/N3urda/hongguoTV/commits?per_page=1"), "sha")
        val hongguotv = stamp(n3raw)

        outFile.writeText("ooiua=$ooiua\nhongguotv=$hongguotv\n")
        logger.lifecycle("upstream snapshot ooiua=$ooiua hongguotv=$hongguotv")
        // 刷新成功后回写固定快照，下次构建不联网也能得到同一份产物。
        if (pinned != null && (ooiua.isNotEmpty() || hongguotv.isNotEmpty())) {
            runCatching {
                pinned.parentFile?.mkdirs()
                pinned.writeText("ooiua=$ooiua\nhongguotv=$hongguotv\n")
            }
        }
    }
}

val stampUpstreamSnapshot = tasks.register<StampUpstreamSnapshotTask>("stampUpstreamSnapshot") {
    pinnedSnapshot.set(rootProject.layout.projectDirectory.file("gradle/upstream_snapshot.properties"))
    refresh.set(
        providers.gradleProperty("refreshUpstreamSnapshot")
            .map { it.toBoolean() }
            .orElse(false),
    )
}

// release 构建前必须跑通单元测试：CI 只有 assembleRelease 一条命令，把质量门禁挂在它上面。
// 用 configureEach 而不是 whenTaskAdded：AGP 可能在脚本求值后才创建 assembleRelease，
// whenTaskAdded 会漏挂（表现为 CI 日志里根本没有 testReleaseUnitTest 任务）。
tasks.configureEach {
    if (name == "assembleRelease" || name == "bundleRelease") {
        dependsOn(tasks.matching { it.name == "testReleaseUnitTest" })
    }
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(
            stampUpstreamSnapshot,
            StampUpstreamSnapshotTask::outputDirectory,
        )
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation(platform("androidx.compose:compose-bom:2025.08.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-ui:1.8.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.08.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

detekt {
    buildUponDefaultConfig = true
    baseline = file("detekt-baseline.xml")
    config.setFrom(files("../config/detekt/detekt.yml"))
    source.setFrom(files("src/main/java", "src/test/java"))
    parallel = true
}

dependencies {
    detektPlugins("io.gitlab.arturbosch.detekt:detekt-formatting:1.23.8")
}

// 上游快照目录 com/hongguo/api 由 sync-upstream-api 每日从 OOIUA 全量覆盖，
// 本地改它等于白改：下次同步立刻回滚，而对它跑 formatting 门禁只会让每日同步把 CI 刷红。
// 因此该目录退出 detekt 分析；Signer 等同源副本在 myline 目录下的副本仍受检。
tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
    exclude("**/com/hongguo/api/**")
}

// 静态门禁接线：让 lint 任务连带跑 detekt。CI 与本地都执行 :app:lintDebug，
// 因此 detekt（含 ktlint 格式规则、baseline 之外的 0 容忍）无需单独 workflow 步骤即可阻断。
afterEvaluate {
    tasks.matching { it.name == "lintDebug" || it.name == "lintRelease" }.configureEach {
        dependsOn(tasks.matching { it.name == "detekt" })
    }
}
