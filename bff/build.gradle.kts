plugins {
    id("message-delivery.quarkus-service")
}

dependencies {
    implementation("io.quarkus:quarkus-rest-jackson")
    implementation("io.quarkus:quarkus-smallrye-health")
}
