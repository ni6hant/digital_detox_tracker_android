plugins {
    id("detox.android.compose.library")
}

android {
    namespace = "org.digitaldetox.feature.reminders"
}

dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:domain"))
}
