plugins {
    `kotlin-dsl`
}

group = "org.digitaldetox.buildlogic"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    implementation(libs.android.gradlePlugin)
    implementation(libs.kotlin.gradlePlugin)
    implementation(libs.compose.gradlePlugin)
    implementation(libs.ksp.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("detoxJvmLibrary") {
            id = "detox.jvm.library"
            implementationClass = "DetoxJvmLibraryPlugin"
        }
        register("detoxAndroidLibrary") {
            id = "detox.android.library"
            implementationClass = "DetoxAndroidLibraryPlugin"
        }
        register("detoxAndroidComposeLibrary") {
            id = "detox.android.compose.library"
            implementationClass = "DetoxAndroidComposeLibraryPlugin"
        }
        register("detoxAndroidApplication") {
            id = "detox.android.application"
            implementationClass = "DetoxAndroidApplicationPlugin"
        }
    }
}
