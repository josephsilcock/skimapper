import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

kotlin {
    jvmToolchain(25)
}

dependencies {
    implementation(project(":core"))
    implementation(libs.kotlinx.io.core)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(kotlin("test"))
}

// Lets the job use the core's internal types, so that they don't have to be public and visible to Swift.
val core = configurations.compileClasspath.get().incoming.artifactView {
    componentFilter { it is ProjectComponentIdentifier }
}.files
tasks.withType<KotlinJvmCompile>().configureEach {
    friendPaths.from(core)
}

application {
    mainClass = "skimapper.job.MainKt"
    applicationDefaultJvmArgs = listOf("-Xmx2g")
}

tasks.run.configure {
    workingDir = rootDir
}

// The tests check the settings in the repository, build a made-up resort, and make packages with the apps' style, fonts, icons and base map.
val resortData = rootProject.layout.projectDirectory.dir("resort-data")
val resortPackage = rootProject.layout.projectDirectory.dir("resorts/verbier")
val madeUpResort = layout.projectDirectory.dir("src/test/made-up-resort")
val formatExamples = rootProject.layout.projectDirectory.dir("formats/examples")

tasks.test {
    inputs.files(fileTree(resortData) { include("*/settings.json") }).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(resortPackage).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(madeUpResort).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(formatExamples).withPathSensitivity(PathSensitivity.RELATIVE)
    environment("RESORT_DATA", resortData.asFile.path)
    environment("RESORT_PACKAGE", resortPackage.asFile.path)
    environment("MADE_UP_RESORT", madeUpResort.asFile.path)
    environment("FORMAT_EXAMPLES", formatExamples.asFile.path)
}
