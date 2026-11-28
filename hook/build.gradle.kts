plugins { alias(libs.plugins.android.library) }
android {
    namespace = "com.forgetwolf.miquidass.hook"
    compileSdk = 37
    defaultConfig { minSdk = 34; consumerProguardFiles("consumer-rules.pro") }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
dependencies {
    implementation(project(":core"))
    implementation(project(":legacy"))
    compileOnly(libs.libxposed.api)
    testImplementation(libs.junit)
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
}
