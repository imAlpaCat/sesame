import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * Signing material never lives in the repository. Locally it comes from the file named by TIDEPASS_KEYSTORE_PROPERTIES
 * (or keystore.properties, git-ignored); in CI from environment variables filled from repository secrets.
 */
val signing = Properties().apply {
    val path = providers.environmentVariable("TIDEPASS_KEYSTORE_PROPERTIES").orNull ?: "keystore.properties"
    rootProject.file(path).takeIf { it.isFile }?.inputStream()?.use(::load)
}
fun signingValue(property: String, variable: String): String? = signing.getProperty(property) ?: providers.environmentVariable(variable).orNull

val versionMajor = 1
val versionMinor = 0
val versionPatch = 0

android {
    namespace = "io.github.imalpacat.tidepass"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.imalpacat.tidepass"
        minSdk = 31
        targetSdk = 36
        versionCode = versionMajor * 10_000 + versionMinor * 100 + versionPatch
        versionName = "$versionMajor.$versionMinor.$versionPatch"
        buildConfigField("String", "SOURCE_URL", "\"https://github.com/imAlpaCat/tidepass\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        androidResources.localeFilters += listOf("zh-rCN", "en")
    }

    val keystore = signingValue("storeFile", "TIDEPASS_KEYSTORE_FILE")
    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = signingValue("storePassword", "TIDEPASS_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "TIDEPASS_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "TIDEPASS_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Unsigned when no key is configured. Never falls back to a throwaway key: that would break updates.
            signingConfig = signingConfigs.findByName("release")
        }
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-preview"
            matchingFallbacks += "release"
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
    lint {
        warningsAsErrors = true
        abortOnError = true
        // Dependency freshness is handled by Dependabot; it must not break an unrelated build overnight.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
        error += setOf("MissingTranslation", "ExtraTranslation", "HardcodedText")
    }
    packaging.resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.core)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.work)
    implementation(libs.play.sms)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.tooling.preview)
    debugImplementation(libs.compose.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext)
}

// Used by the release workflow to refuse a tag that does not match the app.
tasks.register("printVersion") {
    val version = android.defaultConfig.versionName
    doLast { println(version) }
}
