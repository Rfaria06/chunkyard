plugins {
    id("adapter-conventions")
}

dependencies {
    implementation(libs.quarkus.oidc)
    implementation(libs.quarkus.rest)
    implementation(libs.quarkus.agroal)
}
