plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.shadow)
    application
}

group = "nieserverwaltung"
// Muss zum Release-Tag passen: Tag v0.1.0 braucht version = "0.1.0" (siehe .github/workflows/release.yml).
version = "0.1.0"

kotlin {
    // Der Hersteller ist mit festgelegt, damit Gradle keine andere Distribution unterschiebt.
    jvmToolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
        vendor.set(JvmVendorSpec.AMAZON)
    }
    compilerOptions {
        optIn.add("io.ktor.utils.io.ExperimentalKtorApi")
    }
}

application {
    mainClass.set("nieserverwaltung.MainKt")
}

dependencies {
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.server.html.builder)
    implementation(libs.ktor.server.sse)
    implementation(libs.ktor.server.forwarded.header)
    implementation(libs.ktor.server.default.headers)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.server.call.logging)
    implementation(libs.ktor.server.body.limit)
    implementation(libs.ktor.server.htmx)
    implementation(libs.ktor.htmx.html)
    implementation(libs.exposed.core)
    implementation(libs.exposed.jdbc)
    implementation(libs.sqlite.jdbc)
    implementation(libs.bouncycastle)
    implementation(libs.logback)

    testImplementation(kotlin("test"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.ktor.server.test.host)
    testRuntimeOnly(libs.junit.launcher)
}

tasks.test {
    useJUnitPlatform()
}

tasks.shadowJar {
    archiveFileName.set("nieserverwaltung.jar")
    // Shadows Standard (EXCLUDE) verwirft doppelte Service-Dateien, bevor mergeServiceFiles() sie sieht.
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    mergeServiceFiles()
    filesNotMatching("META-INF/services/**") {
        duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    }
    manifest {
        // SQLite lädt eine native Bibliothek; ab Java 24 sonst Warnung beim Start.
        attributes("Enable-Native-Access" to "ALL-UNNAMED")
    }
}

/**
 * Schreibt `BuildConfig.kt` mit der Version aus diesem Skript. Liegt unter `build/`, wird also nie eingecheckt.
 */
abstract class GenerateBuildConfig : DefaultTask() {
    @get:Input
    abstract val version: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val file = outputDir.get().file("nieserverwaltung/BuildConfig.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            |package nieserverwaltung
            |
            |/** Von Gradle erzeugt (build.gradle.kts). Nicht bearbeiten, nicht einchecken. */
            |object BuildConfig {
            |    /** Die `version` aus build.gradle.kts. */
            |    const val VERSION = "${version.get()}"
            |}
            |""".trimMargin(),
        )
    }
}

val generateBuildConfig = tasks.register<GenerateBuildConfig>("generateBuildConfig") {
    version.set(project.version.toString())
    outputDir.set(layout.buildDirectory.dir("generated/buildConfig/kotlin"))
}

// Als Quellverzeichnis eingetragen, hängen compileKotlin und damit test automatisch davon ab.
kotlin.sourceSets.main {
    kotlin.srcDir(generateBuildConfig)
}

// Lokaler Start für die Entwicklung: Port 8085, Daten in dev-data/ (nicht im Repo).
tasks.register<JavaExec>("devRun") {
    group = "application"
    description = "Startet die Nieserverwaltung auf http://localhost:8085, Daten in dev-data/."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("nieserverwaltung.MainKt")
    args("--port", "8085", "--host", "127.0.0.1", "--data-dir", "dev-data")
    workingDir = projectDir
}
