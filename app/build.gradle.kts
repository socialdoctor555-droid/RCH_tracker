import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val keystorePath: String? = System.getenv("KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
val releaseTagName: String? = System.getenv("GITHUB_REF_TYPE")
    ?.takeIf { it == "tag" }
    ?.let {
        System.getenv("GITHUB_REF_NAME")
            ?.removePrefix("sync-v")
            ?.removePrefix("v")
    }
    ?.takeIf { it.isNotBlank() }

fun escapeBuildConfig(raw: String?): String =
    (raw ?: "").trim().replace("\\", "\\\\").replace("\"", "\\\"")

val supabaseUrl: String = escapeBuildConfig(System.getenv("SUPABASE_URL")).trimEnd('/')
val supabasePublishableKey: String = escapeBuildConfig(System.getenv("SUPABASE_PUBLISHABLE_KEY"))

val buildInstantIst: ZonedDateTime = ZonedDateTime.now(ZoneId.of("Asia/Kolkata"))
val buildDateStr: String = escapeBuildConfig(
    buildInstantIst.format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH)),
)
val buildTimeStr: String = escapeBuildConfig(
    buildInstantIst.format(DateTimeFormatter.ofPattern("hh:mm a 'IST'", Locale.ENGLISH)),
)
val buildCommitStr: String = escapeBuildConfig(
    System.getenv("GITHUB_SHA")?.trim()?.take(7)?.takeIf { it.isNotBlank() } ?: "local",
)
val buildBranchStr: String = escapeBuildConfig(
    System.getenv("GITHUB_REF_NAME")?.trim()?.takeIf { it.isNotBlank() } ?: "online-sync",
)

android {
    namespace = "org.rch.register"
    compileSdk = 37

    defaultConfig {
        // Side-by-side package ID so ANM's Janani Sync installs alongside the offline v2.0.0 app.
        applicationId = "org.rch.register.sync"
        minSdk = 26
        targetSdk = 37
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 1
        versionName = releaseTagName ?: "4.0.${System.getenv("GITHUB_RUN_NUMBER") ?: "0"}"
        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"$supabasePublishableKey\"")
        buildConfigField("boolean", "SYNC_ENABLED", "true")
        buildConfigField("String", "BUILD_DATE", "\"$buildDateStr\"")
        buildConfigField("String", "BUILD_TIME", "\"$buildTimeStr\"")
        buildConfigField("String", "GIT_COMMIT", "\"$buildCommitStr\"")
        buildConfigField("String", "GIT_BRANCH", "\"$buildBranchStr\"")
    }
    signingConfigs {
        if (keystorePath != null) create("release") {
            storeFile = file(keystorePath)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            ndk {
                // Keep real-device ARM ABIs only; strips unneeded x86/x86_64 native libs from release APKs.
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/DEPENDENCIES",
                "kotlin-tooling-metadata.json",
            )
        }
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(
        layout.projectDirectory.file("stability_config.conf")
    )
    if (project.findProperty("composeCompilerReports") == "true") {
        reportsDestination.set(layout.buildDirectory.dir("compose_compiler"))
        metricsDestination.set(layout.buildDirectory.dir("compose_compiler"))
    }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

// Room's KSP processor reads/writes shared schema JSONs; prevent Debug and Release KSP from racing.
tasks.matching { it.name == "kspReleaseKotlin" }.configureEach {
    mustRunAfter(tasks.matching { it.name == "kspDebugKotlin" })
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.preview)
    debugImplementation(libs.compose.tooling)
    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.fragment.ktx)
    implementation(libs.lifecycle.runtime)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.sqlite)
    implementation(libs.sqlcipher)
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.biometric)
    implementation(libs.exifinterface)
    implementation(libs.coroutines)
    implementation(libs.okhttp)
    implementation(libs.work.runtime)
    implementation(libs.profileinstaller)
    testImplementation(libs.junit)
}
