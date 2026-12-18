plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    testImplementation(libs.junit)
}

tasks.test {
    useJUnit()
    exclude("**/*SlowTest*")
}

tasks.register<Test>("slowTest") {
    useJUnit()
    include("**/*SlowTest*", "**/*MonteCarlo*")
}

tasks.register("verifyCoreDspPurity") {
    group = "verification"
    description = "Fails if :core-dsp main sources import Android, AndroidX, or Coroutines."
    doLast {
        val forbidden = listOf("import android.", "import androidx.", "import kotlinx.coroutines.")
        fileTree("src/main").matching { include("**/*.kt") }.forEach { file ->
            val content = file.readText()
            forbidden.forEach { prefix ->
                if (content.contains(prefix)) {
                    throw GradleException("Purity violation in ${file.path}: forbidden '$prefix'")
                }
            }
        }
    }
}

tasks.named("check") {
    dependsOn("verifyCoreDspPurity")
}
