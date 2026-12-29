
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

// release 构建前必须跑通单元测试：CI 只有 assembleRelease 一条命令，把质量门禁挂在它上面。
// 用 configureEach 而不是 whenTaskAdded：AGP 可能在脚本求值后才创建 assembleRelease，
// whenTaskAdded 会漏挂（表现为 CI 日志里根本没有 testReleaseUnitTest 任务）。
tasks.configureEach {
    if (name == "assembleRelease" || name == "bundleRelease") {
        dependsOn(tasks.matching { it.name == "testReleaseUnitTest" })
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
// 因此该目录退出 detekt 分析。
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
