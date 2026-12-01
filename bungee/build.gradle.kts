// BungeeCord e forks (Waterfall), Java 8+: entrega no console do proxy; Pix por chat.
repositories {
    maven("https://oss.sonatype.org/content/repositories/snapshots/")
    maven("https://s01.oss.sonatype.org/content/repositories/snapshots/")
}

dependencies {
    compileOnly("net.md-5:bungeecord-api:1.20-R0.2")
    implementation(project(":core"))
}

tasks.named<JavaCompile>("compileJava") { options.release.set(8) }
