plugins {
    id("adapter-conventions")
}

dependencies {
    implementation(libs.quarkus.hibernate.orm)
    implementation(libs.quarkus.jdbc.postgresql)
    implementation(libs.quarkus.flyway)
    implementation(libs.quarkus.flyway.postgresql)
}
