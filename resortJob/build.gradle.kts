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

// The tests check the resort files in the repository.
val resortData = rootProject.layout.projectDirectory.dir("resort-data")

tasks.test {
    inputs.files(fileTree(resortData) { exclude(".source") }).withPathSensitivity(PathSensitivity.RELATIVE)
    environment("RESORT_DATA", resortData.asFile.path)
}
