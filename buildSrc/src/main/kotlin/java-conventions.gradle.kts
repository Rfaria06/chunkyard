plugins {
    java
}

group = "chunkyard"
version = providers.environmentVariable("CHUNKYARD_VERSION").getOrElse("dev")

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

fun library(name: String) = libs.findLibrary(name).get()

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    testImplementation(platform(library("quarkus-bom")))
    testImplementation(library("junit-jupiter"))
    testImplementation(library("assertj"))
    testRuntimeOnly(library("junit-launcher"))
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-parameters", "-Xlint:all,-processing,-serial,-classfile", "-Werror"))
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
