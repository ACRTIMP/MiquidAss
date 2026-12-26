plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}
val p0Stage = providers.gradleProperty("p0Stage").orElse("0").get().toInt().also {
    require(it in 0..3) { "p0Stage must be 0, 1, 2 or 3" }
}
val releaseSigning = providers.gradleProperty("releaseSigning").orElse("false").get().toBooleanStrict()
fun signingEnvironment(name: String): String = providers.environmentVariable(name).orNull
    ?.takeIf { it.isNotBlank() } ?: error("Release signing requires $name")
android {
    namespace = "com.forgetwolf.miquidass"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.forgetwolf.miquidass"
        minSdk = 34
        targetSdk = 35
        versionCode = 73
        versionName = "1.0.13-anchor-scope-custom-budget"
    }
    buildFeatures { compose = true; buildConfig = true }
    // Ship the project license texts and scope notice with standalone APK artifacts.
    sourceSets.getByName("main").assets.srcDir(rootProject.file("LICENSES"))
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    if (releaseSigning) {
        signingConfigs.create("distribution") {
            storeFile = file(signingEnvironment("KEYSTORE_PATH")).also { require(it.isFile) { "Keystore file missing" } }
            storePassword = signingEnvironment("KEYSTORE_PASSWORD")
            keyAlias = signingEnvironment("KEY_ALIAS")
            keyPassword = signingEnvironment("KEY_PASSWORD")
        }
    }
    buildTypes {
        release { isMinifyEnabled = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")) }
        // Default CI artifact: accepted compact build without Compose tooling.
        // Formal signing is explicitly enabled only by the manual distribution build.
        create("compact") {
            initWith(getByName("release"))
            isShrinkResources = true
            isDebuggable = false
            signingConfig = signingConfigs.getByName(if (releaseSigning) "distribution" else "debug")
            matchingFallbacks += listOf("release")
        }
    }
}
kotlin { compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
dependencies {
    implementation(project(":core"))
    implementation(project(":hook")) // Packages the entry; UI must never initialize it.
    implementation(project(":legacy"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    debugImplementation(libs.compose.tooling)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.compose)
    implementation(libs.libxposed.service)
    // R8 needs the externally supplied hook API on its classpath; never package it.
    compileOnly(libs.libxposed.api)
}
