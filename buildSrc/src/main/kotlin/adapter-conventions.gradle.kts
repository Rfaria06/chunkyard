plugins {
    id("java-conventions")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

dependencies {
    implementation(platform(libs.findLibrary("quarkus-bom").get()))
    implementation(project(":core"))
}
