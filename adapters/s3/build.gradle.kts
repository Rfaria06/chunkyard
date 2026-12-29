plugins {
    id("adapter-conventions")
}

dependencies {
    implementation(libs.quarkus.arc)
    implementation(libs.s3) {
        // The small client that comes with Java is enough, and the others are several megabytes.
        exclude(group = "software.amazon.awssdk", module = "apache-client")
        exclude(group = "software.amazon.awssdk", module = "apache5-client")
        exclude(group = "software.amazon.awssdk", module = "netty-nio-client")
    }
    implementation(libs.s3.http)

    testImplementation(libs.testcontainers)
}
