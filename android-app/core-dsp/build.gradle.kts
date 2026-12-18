plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform {
        excludeTags("slow")
    }
}

tasks.register<Test>("slowTest") {
    group = "verification"
    description = "Runs Monte Carlo and zero-allocation slow verification tests"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform {
        includeTags("slow")
    }
}

val verifyCoreDspPurity = tasks.register("verifyCoreDspPurity") {
    group = "verification"
    description = "Fails if :core-dsp references Android or coroutine APIs"
    val sources = fileTree("src") { include("**/*.kt") }
    inputs.files(sources)
    doLast {
        val banned = Regex("""^\s*import\s+(android\.|androidx\.|dalvik\.|kotlinx\.coroutines\.)""")
        val hits = sources.files.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, line ->
                if (banned.containsMatchIn(line)) "${f.path}:${i + 1}: ${line.trim()}" else null
            }
        }
        check(hits.isEmpty()) { "Banned imports in :core-dsp:\n" + hits.joinToString("\n") }
    }
}

tasks.named("check") {
    dependsOn(verifyCoreDspPurity)
}
