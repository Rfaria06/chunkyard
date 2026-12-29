plugins {
    id("adapter-conventions")
}

val standInServer = configurations.create("standInServer")

dependencies {
    implementation(libs.quarkus.arc)
    implementation(libs.docker.java)
    implementation(libs.docker.java.transport)

    standInServer(project(":stand-in-server"))
}

// The tests run a small program in place of Minecraft, in the Docker of this computer.
tasks.test {
    inputs.files(standInServer)
    systemProperty("stand-in-server", standInServer.singleFile.path)
    systemProperty("test-folder", temporaryDir.path)
}
