plugins {
    id("adapter-conventions")
}

dependencies {
    implementation(libs.quarkus.rest.jackson)
    implementation(libs.quarkus.security)
    implementation(libs.quarkus.openapi)
}
