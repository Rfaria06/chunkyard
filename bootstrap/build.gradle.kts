plugins {
    id("java-conventions")
    alias(libs.plugins.quarkus)
}

dependencies {
    implementation(enforcedPlatform(libs.quarkus.bom))
    implementation(project(":core"))
    implementation(project(":adapters:login"))
    implementation(project(":adapters:persistence"))
    implementation(project(":adapters:rest"))
    runtimeOnly(project(":frontend"))

    implementation(libs.quarkus.arc)
    implementation(libs.quarkus.rest)
    implementation(libs.quarkus.health)
    implementation(libs.smallrye.config.files)

    testImplementation(libs.quarkus.junit)
    testImplementation(libs.archunit)
    testImplementation(libs.playwright)
}

// The tests drive the web app in a real browser. Playwright would fetch three of them and tidy up a cache that
// other projects share, so only the one that is needed is installed here.
val browserInstaller = configurations.create("browserInstaller")

dependencies {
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
}
