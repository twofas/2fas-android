plugins {
    alias(libs.plugins.twofasAndroidLibrary)
    alias(libs.plugins.twofasLint)
}

android {
    namespace = "com.twofasapp.core.testing"
}

dependencies {
    api(libs.junit)
    api(libs.kotlinCoroutinesTest)
}