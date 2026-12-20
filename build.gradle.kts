
import dev.detekt.gradle.Detekt

plugins {
    kotlin("multiplatform") version "2.4.21"
    id("org.jetbrains.compose") version "1.13.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
    id("dev.detekt") version "2.0.0-alpha.7"
    id("org.jlleitschuh.gradle.ktlint") version "14.2.0"
}

detekt {
    buildUponDefaultConfig = true
    source.setFrom("src", "tests")
    allRules = false
    config.setFrom(files("$projectDir/config/detekt/detekt.yml"))
}

tasks.withType(Detekt::class.java).configureEach {
    reports {
        html.required.set(true)
        sarif.required.set(true)
        checkstyle.required.set(false)
        markdown.required.set(false)
    }
}

ktlint {
    version.set("1.8.0")
    verbose.set(true)
    outputToConsole.set(true)
    enableExperimentalRules.set(true)
    filter {
        exclude("**/generated/**")
    }
}

kotlin {
    jvm()

    linuxX64 {
        binaries.executable {
            baseName = "Ofis"
            entryPoint = "ofis.platform.main"
        }
    }
    macosArm64 {
        binaries.executable {
            baseName = "Ofis"
            entryPoint = "ofis.platform.main"
        }
    }
    mingwX64 {
        binaries.executable {
            baseName = "Ofis"
            entryPoint = "ofis.platform.main"
        }
    }

    sourceSets {
        all {
            languageSettings.optIn("kotlinx.cinterop.ExperimentalForeignApi")
            languageSettings.optIn("kotlinx.cinterop.BetaInteropApi")
        }
        val commonMain =
            getByName("commonMain") {
                kotlin.srcDirs("src/common/kotlin")
                dependencies {
                    implementation("com.squareup.okio:okio:3.18.2")
                    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
                    implementation("org.jetbrains.compose.runtime:runtime:1.12.2")
                    implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
                    implementation("org.jetbrains.compose.material3:material3:1.13.0")
                    implementation("org.jetbrains.compose.material:material-icons-core:1.7.3")
                }
            }
        val commonTest =
            getByName("commonTest") {
                kotlin.srcDirs("tests/common/kotlin")
                dependencies {
                    implementation(kotlin("test"))
                }
            }
        getByName("jvmMain") {
            dependsOn(commonMain)
            kotlin.srcDirs("src/jvm/kotlin")
        }
        getByName("jvmTest") {
            dependsOn(commonTest)
            kotlin.srcDirs("tests/jvm/kotlin")
            dependencies {
                implementation(kotlin("reflect"))
            }
        }
        val nativeMain =
            create("nativeMain") {
                dependsOn(commonMain)
                kotlin.srcDirs("src/native/kotlin")
            }
        val nativeTest =
            create("nativeTest") {
                dependsOn(commonTest)
            }

        val macosMain =
            create("macosMain") {
                dependsOn(nativeMain)
                kotlin.srcDirs("src/macos/kotlin")
            }
        val linuxMain =
            create("linuxMain") {
                dependsOn(nativeMain)
                kotlin.srcDirs("src/linux/kotlin")
            }
        val windowsMain =
            create("windowsMain") {
                dependsOn(nativeMain)
                kotlin.srcDirs("src/windows/kotlin")
            }

        getByName("linuxX64Main") { dependsOn(linuxMain) }
        getByName("macosArm64Main") { dependsOn(macosMain) }
        getByName("mingwX64Main") { dependsOn(windowsMain) }

        val macosTest =
            create("macosTest") {
                dependsOn(nativeTest)
                kotlin.srcDirs("tests/platform/macos/kotlin")
            }

        getByName("linuxX64Test") { dependsOn(nativeTest) }
        getByName("macosArm64Test") { dependsOn(macosTest) }
        getByName("mingwX64Test") { dependsOn(nativeTest) }

        targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().all {
            binaries.all {
                if (this is org.jetbrains.kotlin.gradle.plugin.mpp.Executable) {
                    val runTaskName = "run${name.replaceFirstChar { it.uppercase() }}${targetName.replaceFirstChar {
                        it
                            .uppercase()
                    }}"
                    tasks.matching { it.name == runTaskName }.configureEach {
                        val runTask = this as? Exec
                        runTask?.let {
                            val argsProperty = project.findProperty("args") as? String
                            if (argsProperty != null) {
                                it.args(*argsProperty.split(" ").toTypedArray())
                            }
                        }
                    }
                }
            }
        }
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest>().configureEach {
    testLogging {
        events("passed", "failed", "skipped")
        showStandardStreams = true
    }
}

tasks.withType<Test>().configureEach {
    testLogging {
        events("passed", "failed", "skipped")
        showExceptions = true
        showCauses = true
        showStackTraces = false
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

tasks.register<Exec>("dmg") {
    group = "package"
    description = "Packages the macOS application as a DMG (macOS only)"
    dependsOn("icon")

    val target = if (System.getProperty("os.arch") == "aarch64") "macosArm64" else "macosX64"
    dependsOn("linkReleaseExecutable${target.replaceFirstChar { it.uppercase() }}")

    commandLine("make", "dmg")
}

tasks.register<Exec>("icon") {
    group = "build"
    description = "Generates application icons"
    commandLine("make", "icon")
}

// A lockfile for what ships, so the dependency scan (trivy) has something to
// read: it cannot resolve build.gradle.kts itself. Only the JVM runtime
// classpath — detekt, ktlint, hot reload and the tests never reach a user, and
// the native targets ship the same libraries. `make lock` rewrites it.
configurations.named("jvmRuntimeClasspath") {
    resolutionStrategy.activateDependencyLocking()
}
