buildscript {
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:${libs.versions.kotlin.get()}")
        classpath("com.google.gms:google-services:4.4.4")
        classpath("com.google.firebase:firebase-crashlytics-gradle:3.0.6")

    }
}

plugins {
    alias(libs.plugins.agpApplication) apply false
    alias(libs.plugins.agpLibrary) apply false

    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.kotlinParcelize) apply false
    alias(libs.plugins.kotlinComposeCompiler) apply false
    alias(libs.plugins.gradleVersions)
    alias(libs.plugins.versionCatalogUpdate)
}


tasks.register("clean", Delete::class) {
    delete(rootProject.buildDir)
}

tasks.register("prcheck", Exec::class) {
    commandLine = "./gradlew formatKotlin lintKotlin testDebugUnitTest".split(" ")
}

tasks.register("prformat", Exec::class) {
    commandLine = "./gradlew formatKotlin lintKotlin".split(" ")
}

tasks.register("libs", Exec::class) {
    commandLine = "./gradlew dependencyUpdates".split(" ")
}

tasks.register("libsFormat", Exec::class) {
    commandLine = "./gradlew versionCatalogFormat".split(" ")
}

//To run and agreggate test reports run:
//./gradlew testDebugUnitTest allUnitTestReport --continue
val allUnitTestReport = tasks.register<TestReport>("allUnitTestReport") {
    group = "verification"
    description = "Aggregates debug unit test HTML reports from all modules into build/reports/allTests/index.html."
    destinationDirectory.set(layout.buildDirectory.dir("reports/allTests"))
    val reportIndex = destinationDirectory.file("index.html")
    doLast {
        val reportFile = reportIndex.get().asFile
        if (reportFile.exists()) {
            logger.lifecycle("Aggregated unit test report: ${reportFile.toURI()}")
        }
    }
}
subprojects {
    val subproject = this
    allUnitTestReport.configure {
        testResults.from(subproject.layout.buildDirectory.dir("test-results/testDebugUnitTest/binary"))
    }
    tasks.withType<Test>().matching { it.name == "testDebugUnitTest" }.configureEach {
        val testTask = this
        allUnitTestReport.configure {
            mustRunAfter(testTask)
        }
    }
}