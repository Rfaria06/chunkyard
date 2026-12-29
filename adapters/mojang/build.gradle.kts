plugins {
    id("adapter-conventions")
}

dependencies {
    implementation(project(":internet"))
    implementation(libs.quarkus.arc)
    implementation(libs.quarkus.jackson)
}
