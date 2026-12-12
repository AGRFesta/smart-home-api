plugins {
    alias(libs.plugins.jvm)
    alias(libs.plugins.springboot)
    alias(libs.plugins.springbootManagement)
    alias(libs.plugins.kotlin.spring)
    alias(libs.plugins.palantir)
}

group = "org.agrfesta.sh"
version = "1.5.0"

kotlin {
    jvmToolchain(21)
    compilerOptions {
        freeCompilerArgs.addAll("-Xjsr305=strict")
    }
}

springBoot {
    buildInfo()
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(project(":core"))
    implementation(project(":persistence"))
    implementation(project(":providers"))
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation(libs.arrow.core)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("tools.jackson.module:jackson-module-kotlin")

    testImplementation(testFixtures(project(":core")))
    testImplementation(testFixtures(project(":persistence")))
    testImplementation(testFixtures(project(":providers")))
    // The provider ports exchange Jackson 2 JsonNode: the tests build those payloads with Jackson 2.
    testImplementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    testImplementation("org.springframework.boot:spring-boot-starter-test") {
        exclude(module = "junit")
        exclude(module = "junit-vintage-engine")
    }
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.junit.jupiter:junit-jupiter-api")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine")
    testImplementation(libs.kotest.assertions.core)
    testImplementation(libs.kotest.assertions.arrow)
    testImplementation(libs.kotest.assertions.json)
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation(libs.testcontainers.redis)
    testImplementation(libs.rest.assured)
    testImplementation(libs.mockk)
    testImplementation(libs.springmockk)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.archunit.junit5)
}

docker {
    name = "agrfesta/smart-home-api:${version}"
    uri("agrfesta/smart-home-api:${version}")
    tag("name", "smart-home-api")
    buildArgs(mapOf("name" to "smart-home-api"))
    copySpec.from("build/libs").into("build/libs")
    pull(true)
    setDockerfile(file("Dockerfile"))
}

tasks.jar {
    enabled = false
}

tasks.withType<Test> {
    useJUnitPlatform()
}
