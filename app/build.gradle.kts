plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}
val p0Stage = providers.gradleProperty("p0Stage").orElse("0").get().toInt().also {
    require(it in 0..3) { "p0Stage must be 0, 1, 2 or 3" }
}
android {
    namespace = "com.forgetwolf.miquidass"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.forgetwolf.miquidass"
        minSdk = 34
        targetSdk = 35
        versionCode = if (p0Stage == 3) 17 else 16
        versionName = "0.1.0-alpha16" + if (p0Stage == 0) "" else "-p0-stage$p0Stage" + if (p0Stage == 1) "-diag7" else if (p0Stage == 2) "-diag1" else if (p0Stage == 3) "-diag10" else ""
    }
    buildFeatures { compose = true; buildConfig = true }
    // Ship the project license texts and scope notice with standalone APK artifacts.
    sourceSets.getByName("main").assets.srcDir(rootProject.file("LICENSES"))
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildTypes {
        release { isMinifyEnabled = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")) }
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
    implementation(libs.compose.preview)
    debugImplementation(libs.compose.tooling)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.compose)
    implementation(libs.libxposed.service)
}
