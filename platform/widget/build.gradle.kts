plugins {
    id("detox.android.compose.library")
}

android {
    namespace = "org.digitaldetox.platform.widget"
}

dependencies {
    api(project(":core:domain"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.kotlinx.coroutines.core)
}
