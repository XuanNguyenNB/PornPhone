import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room3)
    alias(libs.plugins.roborazzi)
}

android {
    // Package is permanent: changing it makes Android treat the app as new (data, license, Drive client lost).
    namespace = "com.xuannguyen.phonewarranty"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.xuannguyen.phonewarranty"
        minSdk = 29
        targetSdk = 37
        versionCode = 15
        versionName = "0.9.4"
        // ML Kit and bundled SQLite ship native code per ABI; every phone shops use is arm64.
        ndk { abiFilters += "arm64-v8a" }
    }

    // Release key lives outside the repo (keystore.properties, gitignored); see docs/release.md.
    val keystore = rootProject.file("keystore.properties").takeIf { it.exists() }
        ?.let { f -> Properties().apply { f.inputStream().use(::load) } }
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = rootProject.file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            optimization { enable = true }
            proguardFiles("proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        // Screenshot tests (Roborazzi) render real resources: fonts, icons.
        unitTests.isIncludeAndroidResources = true
        // Robolectric's SDK 36 sandbox reaches into JDK internals that JDK 25 no longer exports by default.
        unitTests.all { it.jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED", "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED") }
    }
}

room3 {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.navigation.suite)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.androidx.room3.runtime)
    implementation(libs.androidx.sqlite.bundled)
    ksp(libs.androidx.room3.compiler)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.camera.mlkit.vision)
    // Bundled models: work offline, no Play-services download on first scan.
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.zxing.core)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.play.services.auth)
    implementation(libs.androidx.work.runtime)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// Bundled SQLite's Android artifact has no desktop binary, so unit tests that open the real database
// (BackupTest) load the one the JVM artifact ships for this machine.
val hostSqlite: Configuration by configurations.creating
dependencies { hostSqlite(libs.androidx.sqlite.bundled.jvm) { isTransitive = false } }
val hostSqliteDir = layout.buildDirectory.dir("host-sqlite")
val extractHostSqlite = tasks.register<Sync>("extractHostSqlite") {
    val os = System.getProperty("os.name").lowercase()
    val arm = System.getProperty("os.arch") in setOf("aarch64", "arm64")
    val platform = when { "mac" in os -> "osx_arm64"; "win" in os -> "windows_x64"; arm -> "linux_arm64"; else -> "linux_x64" }
    from(zipTree(hostSqlite.singleFile)) { include("natives/$platform/*"); eachFile { path = name } }
    includeEmptyDirs = false
    into(hostSqliteDir)
}
tasks.withType<Test>().configureEach {
    dependsOn(extractHostSqlite)
    systemProperty("java.library.path", hostSqliteDir.get().asFile.path)
}
