plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}


// Keep the generated official Gradle Wrapper pinned to the same verified release.
tasks.wrapper {
    gradleVersion = "9.9.4"
    distributionType = Wrapper.DistributionType.BIN
    distributionSha256Sum = "b2e9488498a2495d12f499d55c9a16fc48b1961ef051d384e13276e333de9f9b"
}
