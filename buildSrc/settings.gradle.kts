dependencyResolutionManagement {
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

providers.environmentVariable("CHUNKYARD_BUILD_DIR").orNull?.let { buildDir ->
    gradle.lifecycle.beforeProject {
        layout.buildDirectory = file("$buildDir/buildSrc")
    }
}
