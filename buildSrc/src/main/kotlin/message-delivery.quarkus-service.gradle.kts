/*
 * Build policy shared by every Quarkus service in this repository.
 *
 * A service's build file applies this plugin and declares only the Quarkus
 * extensions it needs; the Java version and Quarkus platform are decided here
 * and nowhere else. Repositories live in the root settings (FAIL_ON_PROJECT_REPOS); JUnit Platform and
 * the test log manager are configured by the Quarkus plugin itself.
 */
plugins {
    id("io.quarkus")
}

group = "br.com.lazarin"
version = "0.1.0-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

val libs = versionCatalogs.named("libs")

dependencies {
    implementation(enforcedPlatform(libs.findLibrary("quarkus-bom").get()))
    testImplementation("io.quarkus:quarkus-junit")
    testImplementation("io.rest-assured:rest-assured")
}

tasks.withType<JavaCompile>().configureEach {
    // Quarkus REST and CDI resolve parameter names by reflection.
    options.compilerArgs.add("-parameters")
}
