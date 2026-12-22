plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.detekt)
}

// One run over both modules; it reads sources only and needs no compilation.
detekt {
    buildUponDefaultConfig = true
    config.setFrom("config/detekt.yml")
    source.setFrom("core/src/main/kotlin", "app/src/main/kotlin")
}

// detekt brings its own Kotlin compiler, which must not be lifted to the project's version.
configurations.named("detekt") {
    resolutionStrategy.eachDependency {
        if (requested.group == "org.jetbrains.kotlin") useVersion("2.0.21")
    }
}

val ktlintVersion = libs.versions.ktlint.get()
subprojects {
    apply(plugin = "org.jlleitschuh.gradle.ktlint")
    extensions.configure<org.jlleitschuh.gradle.ktlint.KtlintExtension> { version.set(ktlintVersion) }
}
