rootProject.name = "chunkyard"

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

include(
    "core",
    "adapters:docker",
    "adapters:files",
    "adapters:login",
    "adapters:minecraft",
    "adapters:mojang",
    "adapters:persistence",
    "adapters:rest",
    "adapters:s3",
    "frontend",
    "bootstrap",
    "stand-in-server",
)

// On an exFAT disk, macOS puts a hidden "._" twin next to every file, and compilers trip over those in the
// build output. CHUNKYARD_BUILD_DIR moves the output of all modules to another disk, see docs/development.md.
providers.environmentVariable("CHUNKYARD_BUILD_DIR").orNull?.let { buildDir ->
    gradle.lifecycle.beforeProject {
        layout.buildDirectory = file("$buildDir/${path.removePrefix(":").replace(':', '/')}")
    }
}
