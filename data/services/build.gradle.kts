plugins {
    alias(libs.plugins.twofasAndroidLibrary)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.twofasLint)
}

android {
    namespace = "com.twofasapp.data.services"
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:otp"))
    implementation(project(":core:cipher"))
    implementation(project(":data:cloud"))

    implementation(project(":parsers"))

    implementation(libs.bundles.room)
    implementation(libs.kotlinCoroutines)
    implementation(libs.kotlinSerialization)
    implementation(libs.timber)
    implementation(libs.workManager)

    testImplementation(libs.bouncyCastle)
}