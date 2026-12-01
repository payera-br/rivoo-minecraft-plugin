plugins {
    id("com.gradleup.shadow")
}

// O jar único, para todo servidor: Bukkit (plugin.yml; a entrada em Java 8 escolhe a implementação:
// Paper 1.20.5+ em Java 21 usa a do módulo paper, o resto a do bukkit), BungeeCord (bungee.yml) e
// Velocity (velocity-plugin.json).
dependencies {
    implementation(project(":bukkit"))
    implementation(project(":paper"))
    implementation(project(":velocity"))
    implementation(project(":bungee"))
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching(listOf("plugin.yml", "bungee.yml", "velocity-plugin.json")) { expand("version" to project.version) }
}

tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
    archiveBaseName.set("rivoo-minecraft")
    archiveClassifier.set("")
    relocate("com.google.zxing", "dev.rivoo.minecraft.libs.zxing")
    relocate("com.google.gson", "dev.rivoo.minecraft.libs.gson")
    // Os plugin.yml e config.yml dos módulos ficam de fora: valem os deste.
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
}

tasks.jar { enabled = false }
tasks.build { dependsOn(tasks.named("shadowJar")) }
