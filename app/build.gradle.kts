plugins {
    id("buildlogic.java-application-conventions")
}

group = "com.pgt.orca"
version = "0.1.0"

dependencies {
    // Dagger
    implementation("com.google.dagger:dagger:2.47")
    annotationProcessor("com.google.dagger:dagger-compiler:2.47")

    // OkHttp for GitHub API calls
    implementation("com.squareup.okhttp3:okhttp:4.11.0")

    // Gson for JSON parsing
    implementation("com.google.code.gson:gson:2.10.1")

    // SparkJava for lightweight HTTP server (GitHub webhook listener)
    implementation("com.sparkjava:spark-core:2.9.4")

    // Mockito for mocking in tests
    testImplementation("org.mockito:mockito-core:5.5.0")
    testImplementation("org.mockito:mockito-junit-jupiter:5.5.0")
    
    // MockWebServer for HTTP client testing
    testImplementation("com.squareup.okhttp3:mockwebserver:4.11.0")

    // Lombok
    compileOnly("org.projectlombok:lombok:1.18.30")
    annotationProcessor("org.projectlombok:lombok:1.18.30")

    testCompileOnly("org.projectlombok:lombok:1.18.30")
    testAnnotationProcessor("org.projectlombok:lombok:1.18.30")
    
    // Environment variable loading
    implementation("io.github.cdimascio:dotenv-java:3.0.0")
    
    // Logging
    implementation("org.slf4j:slf4j-api:2.0.9")
    implementation("ch.qos.logback:logback-classic:1.4.11")
}

application {
    mainClass.set("orca.cli.Main")
}

// Configure the run task to use the project root directory
tasks.named<JavaExec>("run") {
    workingDir = rootProject.projectDir
}
