import com.github.jk1.license.filter.LicenseBundleNormalizer
import com.github.jk1.license.render.ReportRenderer
import licenses.LibraryList
import licenses.LicenseFile

plugins {
    id("java-conventions")
    alias(libs.plugins.quarkus)
    id("com.github.jk1.dependency-license-report")
}

dependencies {
    implementation(enforcedPlatform(libs.quarkus.bom))
    implementation(project(":core"))
    implementation(project(":adapters:curseforge"))
    implementation(project(":adapters:docker"))
    implementation(project(":adapters:fabric"))
    implementation(project(":adapters:files"))
    implementation(project(":adapters:forge"))
    implementation(project(":adapters:formats"))
    implementation(project(":adapters:login"))
    implementation(project(":adapters:mcstatus"))
    implementation(project(":adapters:minecraft"))
    implementation(project(":adapters:modrinth"))
    implementation(project(":adapters:mojang"))
    implementation(project(":adapters:papermc"))
    implementation(project(":adapters:persistence"))
    implementation(project(":adapters:rest"))
    implementation(project(":adapters:s3"))
    runtimeOnly(project(":frontend"))

    implementation(libs.quarkus.arc)
    implementation(libs.quarkus.rest)
    implementation(libs.quarkus.health)
    implementation(libs.smallrye.config.files)

    testImplementation(libs.quarkus.junit)
    testImplementation(libs.archunit)
    testImplementation(libs.playwright)
    testImplementation(libs.docker.java)
    testImplementation(libs.docker.java.transport)
}

// The tests drive the web app in a real browser. Playwright would fetch three of them and tidy up a cache that
// other projects share, so only the one that is needed is installed here.
val standInServer = configurations.create("standInServer")
val browserInstaller = configurations.create("browserInstaller")

dependencies {
    standInServer(project(":stand-in-server"))
    browserInstaller(libs.playwright)
}

val installBrowser = tasks.register<JavaExec>("installBrowser") {
    val done = layout.buildDirectory.file("browser-installed")
    inputs.property("playwright", libs.versions.playwright)
    outputs.file(done)
    classpath = browserInstaller
    mainClass = "com.microsoft.playwright.CLI"
    args("install", "--only-shell", "chromium")
    if (providers.environmentVariable("CI").isPresent) {
        args("--with-deps")
    }
    environment("PLAYWRIGHT_SKIP_BROWSER_GC", "1")
    doLast { done.get().asFile.writeText("") }
}

tasks.test {
    dependsOn(installBrowser)
    environment("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")
    systemProperty("java.util.logging.manager", "org.jboss.logmanager.LogManager")
    // The tests create servers in the Docker of this computer, with a small program in place of Minecraft.
    inputs.files(standInServer)
    systemProperty("stand-in-server", standInServer.singleFile.path)
    // What is left from the last time would show up as servers that are only found in the backups.
    val data = temporaryDir.resolve("data")
    doFirst { data.deleteRecursively() }
    systemProperty("chunkyard.data-dir", data.path)
}

// licenses.txt goes with every copy of Chunkyard. The build fails if a new library brings a license that is not in
// licenses/allowed.json, because then Chunkyard may not be allowed to use it.
val licenses = rootProject.layout.projectDirectory.dir("licenses")

licenseReport {
    // What Quarkus really packs, which is more than the dependencies above ask for.
    configurations = arrayOf("quarkusProdRuntimeClasspathConfiguration")
    excludeGroups = arrayOf("chunkyard.*")
    excludeBoms = true
    unionParentPomLicenses = false
    allowedLicensesFile = licenses.file("allowed.json")
    filters = arrayOf(LicenseBundleNormalizer())
    renderers = arrayOf<ReportRenderer>(LibraryList(licenses.dir("texts").asFile))
}

val webLicenses = configurations.create("webLicenses")

dependencies {
    webLicenses(project(":frontend", "webPackages"))
}

val writeLicenses = tasks.register<LicenseFile>("writeLicenses") {
    dependsOn(tasks.generateLicenseReport, tasks.checkLicense)
    intro = licenses.file("intro.txt")
    values = mapOf("version" to version.toString(), "source" to providers.environmentVariable("CHUNKYARD_SOURCE").getOrElse("unknown"))
    libraries = file("${licenseReport.outputDir}/${LibraryList.NAME}")
    webPackages = layout.file(webLicenses.elements.map { it.single().asFile })
    allowed = licenses.file("allowed.json")
    ownLicense = rootProject.layout.projectDirectory.file("LICENSE")
    folder = layout.buildDirectory.dir("licenses")
}

tasks.processResources {
    from(writeLicenses) {
        into("META-INF/resources")
    }
}
