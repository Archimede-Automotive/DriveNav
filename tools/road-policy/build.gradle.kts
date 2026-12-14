plugins { kotlin("jvm") version "2.0.21" }
repositories { mavenCentral() }
kotlin {
 jvmToolchain(17)
 sourceSets.named("main") {
  kotlin.srcDir("../../app/src/main/java/com/archimede/drivenav/localroad")
  kotlin.include("RoadModels.kt", "RoadSpeedPolicy.kt", "ExplicitSpeedParser.kt", "PilotPolicyCli.kt")
 }
}
tasks.register<Jar>("pilotJar") {
 archiveFileName.set("drivenav-policy.jar")
 destinationDirectory.set(layout.buildDirectory.dir("pilot"))
 duplicatesStrategy=DuplicatesStrategy.EXCLUDE
 manifest { attributes["Main-Class"]="com.archimede.drivenav.localroad.PilotPolicyCli" }
 from(sourceSets.main.get().output)
 from({ configurations.runtimeClasspath.get().map { if(it.isDirectory) it else zipTree(it) } })
 exclude("META-INF/*.SF","META-INF/*.RSA","META-INF/*.DSA")
}
