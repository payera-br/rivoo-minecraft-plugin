// Velocity 3.x (Java 17+): delivery runs on the proxy console; Pix via chat.
dependencies {
    compileOnly("com.velocitypowered:velocity-api:3.3.0-SNAPSHOT")
    implementation(project(":core"))
}

tasks.named<JavaCompile>("compileJava") { options.release.set(17) }
