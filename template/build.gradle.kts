plugins { java }

version = "1.0.0"
val gethooked = "2.1.0"

repositories {
    mavenCentral()
    maven("https://skonstruct.github.io/maven")
}

val checker by configurations.creating

dependencies {
    compileOnly("io.github.skonstruct:gethooked-api:$gethooked")
    checker("io.github.skonstruct:gethooked:$gethooked")
}

// the game's own Java is too old for gethooked, SKradle brings a newer one
tasks.compileJava { options.release = 24; options.encoding = "UTF-8" }

tasks.processResources { filesMatching("mod.json") { filter { it.replace("\${version}", version.toString()) } } }

/** build/distributions/my-mod-1.0.0.zip: drop it on SKradle's Mods page. */
val mod by tasks.registering(Zip::class) {
    from(sourceSets.main.get().output)
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}
tasks.assemble { dependsOn(mod) }

/** gradle checkMod -Pgame="<folder of Spiral Knights>": would it start, and what does it find in the game? */
val checkMod by tasks.registering(JavaExec::class) {
    classpath = checker
    mainClass = "com.sirdank.gethooked.runtime.Check"
    val game = providers.gradleProperty("game")
    inputs.files(mod)
    argumentProviders.add(CommandLineArgumentProvider {
        listOf("check") + (if (game.isPresent) listOf("--game", game.get()) else listOf()) + mod.get().archiveFile.get().asFile.path
    })
}
tasks.check { dependsOn(checkMod) }
