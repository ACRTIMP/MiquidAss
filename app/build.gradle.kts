plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "com.forgetwolf.miquidass"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.forgetwolf.miquidass"
        minSdk = 34
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-alpha01"
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildTypes {
        release { isMinifyEnabled = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")) }
    }
}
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
