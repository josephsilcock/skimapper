plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvmToolchain(25)
}

android {
    namespace = "skimapper.android"
    compileSdk {
        version = release(libs.versions.androidSdk.get().toInt()) {
            minorApiLevel = libs.versions.androidSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        // A placeholder, to be chosen properly before the first store release.
        applicationId = "io.github.josephsilcock.skimapper"
        minSdk = libs.versions.androidMinSdk.get().toInt()
        targetSdk = libs.versions.androidSdk.get().toInt()
        versionCode = 1
        versionName = "0.1"
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    // The one copy of the resort package, which the iPhone app includes too.
    sourceSets.named("main") {
        assets.directories.add("../resorts")
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.maplibre.android)
}
