plugins {
    java
    id("org.springframework.boot") version "3.4.3"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "com.smartstock"
version = "0.0.1-SNAPSHOT"

// On Windows with non-ASCII workspace paths (e.g. Vietnamese chars) and non-UTF8 ACP,
// java.exe parses @argfile classpaths using native ACP, causing ClassNotFoundException in Test workers.
// Redirect build output to an ASCII temp directory only in that specific Windows + non-ASCII case.
val isWindows = System.getProperty("os.name").lowercase().contains("win")
if (isWindows && projectDir.absolutePath.any { it.code > 127 }) {
    val asciiTempRoot = System.getProperty("java.io.tmpdir")
        ?.takeIf { path -> path.all { it.code <= 127 } }
        ?: "C:/Temp"
    layout.buildDirectory.set(file("$asciiTempRoot/smartstock-backend-build"))
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-actuator")

    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")

    implementation("io.jsonwebtoken:jjwt-api:0.12.6")
    runtimeOnly("io.jsonwebtoken:jjwt-impl:0.12.6")
    runtimeOnly("io.jsonwebtoken:jjwt-jackson:0.12.6")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.security:spring-security-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.release.set(21)
}

tasks.withType<Test> {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
        showExceptions = true
        showCauses = true
        showStackTraces = true
    }
}
