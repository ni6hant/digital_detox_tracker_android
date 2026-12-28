plugins {
    id("detox.android.compose.library")
}

android {
    namespace = "org.digitaldetox.feature.trackers"
}

dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:domain"))
    implementation(libs.androidx.compose.material.icons.core)
}
