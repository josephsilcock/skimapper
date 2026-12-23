import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
    // Part of the Android Gradle plugin, so its version is already set.
    id("com.android.lint")
}

kotlin {
    jvmToolchain(25)

    jvm()

    android {
        namespace = "skimapper.core"
        compileSdk {
            version = release(libs.versions.androidSdk.get().toInt()) {
                minorApiLevel = libs.versions.androidSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.androidMinSdk.get().toInt()
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "SkiMapperCore"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.io.core)
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

// The tests read the same resort package that the apps include.
val resortPackage = rootProject.layout.projectDirectory.dir("resorts/verbier")

tasks.withType<Test>().configureEach {
    inputs.dir(resortPackage).withPathSensitivity(PathSensitivity.RELATIVE)
    environment("RESORT_PACKAGE", resortPackage.asFile.path)
}

tasks.withType<KotlinNativeSimulatorTest>().configureEach {
    inputs.dir(resortPackage).withPathSensitivity(PathSensitivity.RELATIVE)
    // simctl passes variables with this prefix on to the test process.
    environment("SIMCTL_CHILD_RESORT_PACKAGE", resortPackage.asFile.path)
}
