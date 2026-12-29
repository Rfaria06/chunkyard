plugins {
    id("java-conventions")
    `java-library`
}

dependencies {
    implementation(platform(libs.quarkus.bom))
    api(libs.quarkus.jackson)
    implementation(libs.quarkus.arc)
}
