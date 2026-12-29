plugins {
    id("java-conventions")
}

// Runs bun and packs the finished web app into a jar, from which Quarkus serves it.

val installPackages = tasks.register<Exec>("installPackages") {
    val done = layout.buildDirectory.file("packages-installed")
    inputs.files("package.json", "bun.lock")
    outputs.file(done)
    commandLine("bun", "install", "--frozen-lockfile")
    doLast { done.get().asFile.writeText("") }
}

fun bunInputs(task: Task) = with(task) {
    dependsOn(installPackages)
    inputs.files("package.json", "bun.lock", "vite.config.ts", "tsconfig.json", rootProject.file("openapi.yaml"))
    inputs.files(fileTree("src") { exclude("lib/api/schema.d.ts") })
    inputs.dir("static")
}

val buildWebApp = tasks.register<Exec>("buildWebApp") {
    bunInputs(this)
    inputs.property("version", version)
    inputs.property("source", providers.environmentVariable("CHUNKYARD_SOURCE"))
    environment("CHUNKYARD_VERSION", version)
    outputs.dir(layout.buildDirectory.dir("web"))
    outputs.cacheIf { true }
    commandLine("bun", "run", "build")
}

val checkWebApp = tasks.register<Exec>("checkWebApp") {
    bunInputs(this)
    mustRunAfter(buildWebApp)
    val done = layout.buildDirectory.file("checked")
    outputs.file(done)
    commandLine("bun", "run", "check")
    doLast { done.get().asFile.writeText("") }
}

tasks.processResources {
    from(buildWebApp) {
        into("META-INF/resources")
        exclude("licenses.json")
    }
}

// The licenses of the packages in the web app, for licenses.txt in bootstrap.
configurations.create("webPackages")
artifacts.add("webPackages", layout.buildDirectory.file("web/licenses.json")) { builtBy(buildWebApp) }

tasks.check {
    dependsOn(checkWebApp)
}
