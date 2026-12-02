plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "com.forgetwolf.miquidass"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.forgetwolf.miquidass"
        minSdk = 34
        targetSdk = 35
        versionCode = 16
        versionName = "0.1.0-alpha16"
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
