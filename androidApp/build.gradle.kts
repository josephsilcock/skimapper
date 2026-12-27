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

    // The trial resort, for the tests.
    sourceSets.named("debug") {
        assets.directories.add("../resorts")
    }
}

val appPackage = configurations.dependencyScope("appPackage")
val appPackageFiles = configurations.resolvable("appPackageFiles") { extendsFrom(appPackage.get()) }

abstract class CopyAppPackage @Inject constructor(private val files: FileSystemOperations) : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val source: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val assets: DirectoryProperty

    @TaskAction
    fun copy() {
        files.sync {
            from(source)
            into(assets)
        }
    }
}

// The Android Gradle plugin can only add a folder made by a task in this project, so this copies the resort job's.
val copyAppPackage = tasks.register<CopyAppPackage>("copyAppPackage") { source.from(appPackageFiles) }

androidComponents {
    onVariants { it.sources.assets?.addGeneratedSourceDirectory(copyAppPackage, CopyAppPackage::assets) }
}

dependencies {
    appPackage(project(path = ":resortJob", configuration = "appPackage"))
    implementation(project(":core"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.maplibre.android)
}
