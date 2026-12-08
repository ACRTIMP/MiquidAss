plugins { alias(libs.plugins.android.library) }
val p0Stage = providers.gradleProperty("p0Stage").orElse("0").get().toInt().also {
    require(it in 0..3) { "p0Stage must be 0, 1, 2 or 3" }
}
val p0Trace = providers.gradleProperty("p0Trace").orElse("false").get().toBooleanStrict()
require(!p0Trace || p0Stage == 3) { "p0Trace requires p0Stage=3" }
val hookAuditProfile = providers.gradleProperty("hookAuditProfile").orElse("NORMAL").get().also {
    require(it in setOf("NORMAL", "ENTRY_ONLY", "DIAGNOSTICS_ONLY", "PLACEMENT_ONLY", "PLACEMENT_DIAGNOSTICS")) {
        "Unknown hookAuditProfile: $it"
    }
}
android {
    namespace = "com.forgetwolf.miquidass.hook"
    compileSdk = 37
    defaultConfig { minSdk = 34; consumerProguardFiles("consumer-rules.pro") }
    buildFeatures { buildConfig = true }
    defaultConfig {
        buildConfigField("int", "P0_STAGE", p0Stage.toString())
        buildConfigField("boolean", "P0_TRACE", p0Trace.toString())
        buildConfigField("String", "HOOK_AUDIT_PROFILE", "\"$hookAuditProfile\"")
    }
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
