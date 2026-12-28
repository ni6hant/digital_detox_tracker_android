plugins {
    id("detox.android.compose.library")
}

android {
    namespace = "org.digitaldetox.feature.achievements"
}

dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:domain"))
}
