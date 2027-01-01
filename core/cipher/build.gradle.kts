plugins {
    alias(libs.plugins.twofasAndroidLibrary)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.twofasLint)
}

android {
    namespace = "com.twofasapp.cipher"
}

dependencies {
    implementation(project(":core:common"))

    implementation(libs.argon2kt)
    implementation(libs.kotlinCoroutines)
    implementation(libs.kotlinSerialization)

    testImplementation(libs.bouncyCastle)
}