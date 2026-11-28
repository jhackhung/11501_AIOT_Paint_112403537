plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.example.paintserver"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.paintserver"
        minSdk = 25
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}

dependencies {
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.constraintlayout)
}
