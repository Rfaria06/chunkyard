rootProject.name = "chunkyard"

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

include(
    "core",
    "adapters:login",
    "adapters:persistence",
    "adapters:rest",
    "frontend",
    "bootstrap",
)

// On an exFAT disk, macOS puts a hidden "._" twin next to every file, and compilers trip over those in the
// build output. CHUNKYARD_BUILD_DIR moves the output of all modules to another disk, see docs/development.md.
providers.environmentVariable("CHUNKYARD_BUILD_DIR").orNull?.let { buildDir ->
    gradle.lifecycle.beforeProject {
        layout.buildDirectory = file("$buildDir/${path.removePrefix(":").replace(':', '/')}")
    }
}
