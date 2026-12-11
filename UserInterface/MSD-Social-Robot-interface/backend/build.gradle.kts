plugins { kotlin("jvm"); kotlin("plugin.serialization"); application }
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
application { mainClass.set("edu.rit.campus.backend.ServerKt") }
dependencies {
    implementation(project(":core"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.0")
    implementation("org.jsoup:jsoup:1.23.2")
    testImplementation(kotlin("test-junit"))
}

tasks.register<JavaExec>("updateCampusData") {
    group = "application"
    description = "Collect and validate public RIT information into an offline package."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("edu.rit.campus.backend.updater.UpdateMainKt")
    if (providers.gradleProperty("campusDue").orNull == "true") args("--due")
    providers.gradleProperty("campusOnly").orNull?.let { args("--only", it) }
    args("--output", providers.gradleProperty("campusOutput").getOrElse("${rootProject.projectDir}/data/generated"))
}
