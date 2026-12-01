
dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT")
    // Só para ler a resposta dos comandos de plugin no console: o servidor já traz o log4j-core.
    compileOnly("org.apache.logging.log4j:log4j-core:2.24.1")
    implementation(project(":core"))
    implementation("com.google.zxing:core:3.5.3")

    testImplementation("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    testImplementation("org.mockbukkit.mockbukkit:mockbukkit-v1.21:4.116.3")
    testImplementation(testFixtures(project(":core")))
}

// O jar publicado sai do módulo dist (entrada única para todos os servidores).
