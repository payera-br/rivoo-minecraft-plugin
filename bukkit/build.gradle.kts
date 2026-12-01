// Spigot, Paper antigo e forks, do 1.8.8 ao mais novo, em Java 8: compila contra a API do 1.8.8 e
// usa os recursos mais novos (mapa novo, títulos, mão secundária) por reflexão quando existem.
repositories {
    maven("https://hub.spigotmc.org/nexus/content/repositories/snapshots/")
    maven("https://oss.sonatype.org/content/repositories/snapshots/")
}

dependencies {
    compileOnly("org.spigotmc:spigot-api:1.8.8-R0.1-SNAPSHOT")
    // Só para ler a resposta dos comandos no console: o servidor já traz o log4j-core (2.0 no 1.8).
    compileOnly("org.apache.logging.log4j:log4j-core:2.24.1")
    implementation(project(":core"))
    implementation("com.google.zxing:core:3.5.3")
}

tasks.named<JavaCompile>("compileJava") { options.release.set(8) }
