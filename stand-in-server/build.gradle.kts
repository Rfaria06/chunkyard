plugins {
    id("java-conventions")
}

// Tests run this in place of a Minecraft server, which would take a minute to start and need its licence accepted.
tasks.jar {
    manifest {
        attributes("Main-Class" to "chunkyard.standin.StandInServer")
    }
}
