plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.kotlinAndroid)
    alias(libs.plugins.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "io.github.deeplycoffee.mutsumi"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.github.deeplycoffee.mutsumi"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.2.0-dev"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    packaging.jniLibs.useLegacyPackaging = true
    buildFeatures { compose = true }
    sourceSets.getByName("androidTest").assets.srcDir("schemas")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

ksp { arg("room.schemaLocation", file("schemas").absolutePath) }

dependencies {
    implementation(libs.ocr)
    implementation(project(":ledger"))
    implementation(libs.activity)
    implementation(libs.viewmodel)
    implementation(platform(libs.compose.bom))
    implementation(libs.material)
    implementation(libs.room)
    implementation(libs.cipher)
    ksp(libs.compiler)
    androidTestImplementation(libs.runner)
    androidTestImplementation(libs.androidJunit)
    testImplementation(libs.junit)
}
