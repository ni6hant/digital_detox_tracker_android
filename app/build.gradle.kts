plugins {
    id("detox.android.application")
}

android {
    namespace = "org.digitaldetox.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.digitaldetox.tracker"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    buildFeatures {
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:data"))
    implementation(project(":core:ui"))
    implementation(project(":feature:trackers"))
    implementation(project(":feature:reminders"))
    implementation(project(":feature:achievements"))
    implementation(project(":feature:settings"))
    implementation(project(":platform:notifications"))
    implementation(project(":platform:widget"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// SEC-002 / SEC-001: verify the merged manifest of each variant against a permission allowlist.
val allowedPermissions = setOf(
    "android.permission.POST_NOTIFICATIONS",
    "android.permission.RECEIVE_BOOT_COMPLETED",
    "android.permission.WAKE_LOCK",
)

fun registerMergedManifestCheck(variant: String, mergedManifest: File) = tasks.register("verify${variant.replaceFirstChar { it.uppercase() }}MergedManifest") {
    group = "verification"
    description = "Fails if the merged $variant manifest requests a permission outside the allowlist (SEC-001, SEC-002)."
    inputs.file(mergedManifest)
    doLast {
        val text = mergedManifest.readText()
        val permissions = Regex("uses-permission[^>]*android:name=\"([^\"]+)\"").findAll(text).map { it.groupValues[1] }.toSet()
        // AndroidX Core adds a signature-level self permission that protects dynamically registered receivers.
        // It grants no access to other apps or data and is allowed.
        val effectiveAllowed = allowedPermissions + permissions.filter { it.endsWith(".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION") }
        val forbidden = permissions - effectiveAllowed
        val required = setOf("android.permission.POST_NOTIFICATIONS")
        logger.lifecycle("Merged $variant manifest permissions: ${permissions.sorted()}")
        if (forbidden.isNotEmpty()) {
            throw GradleException("Forbidden permissions in merged $variant manifest: $forbidden")
        }
        val missing = required - permissions
        if (missing.isNotEmpty()) {
            throw GradleException("Expected permissions missing from merged $variant manifest: $missing")
        }
        if (permissions.contains("android.permission.INTERNET")) {
            throw GradleException("INTERNET must never be present (SEC-002)")
        }
    }
}

androidComponents {
    onVariants { variant ->
        val manifestFile = variant.outputs.first().let {
            // merged manifest is produced by the process<Variant>MainManifest task
            layout.buildDirectory.file("intermediates/merged_manifests/${variant.name}/process${variant.name.replaceFirstChar { c -> c.uppercase() }}Manifest/AndroidManifest.xml").get().asFile
        }
        val cap = variant.name.replaceFirstChar { it.uppercase() }
        val check = registerMergedManifestCheck(cap, manifestFile)
        tasks.matching { it.name == "assemble$cap" }.configureEach { finalizedBy(check) }
    }
}
