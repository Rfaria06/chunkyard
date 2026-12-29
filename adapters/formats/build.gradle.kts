plugins {
    id("adapter-conventions")
}

dependencies {
    implementation(libs.quarkus.arc)
    implementation(libs.quarkus.jackson)
    implementation(libs.jackson.toml)
    implementation(libs.jackson.yaml)
}
