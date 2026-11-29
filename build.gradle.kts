import org.jetbrains.changelog.Changelog
import org.jetbrains.changelog.markdownToHTML
import org.jetbrains.changelog.tasks.PatchChangelogTask
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.Writer
import java.time.Instant
import java.util.*

fun properties(key: String) = providers.gradleProperty(key)
fun environment(key: String) = providers.environmentVariable(key)

plugins {
    id("java") // Java support
    id("idea")
    id("groovy")
    alias(libs.plugins.kotlin) // Kotlin support
    alias(libs.plugins.intelliJPlatform) // IntelliJ Platform Gradle Plugin
    alias(libs.plugins.changelog) // Gradle Changelog Plugin
    alias(libs.plugins.qodana) // Gradle Qodana Plugin
    alias(libs.plugins.kover) // Gradle Kover Plugin
    id("info.solidsoft.pitest") version "1.19.0-rc.2"
}

group = properties("pluginGroup").get()
version = properties("pluginVersion").get()

// Set the JVM language level used to build the project. Use Java 11 for 2020.3+, and Java 17 for 2022.2+.
kotlin {
    jvmToolchain {
        languageVersion = JavaLanguageVersion.of(17) // to support 2023.3.8 and 2024.1.7
        @Suppress("UnstableApiUsage")
        vendor = JvmVendorSpec.JETBRAINS
    }
    compilerOptions {
        // Enables Kotlin Context Parameters (Kotlin 2.2+ preview).
        // Lets functions and properties declare implicit dependencies
        // so we don’t need to pass them explicitly everywhere.
        freeCompilerArgs.add("-Xcontext-parameters")

        // Enables Nested Type Aliases (Kotlin preview).
        // Lets us define type aliases inside other types (e.g. inside classes or objects),
        // improving readability and encapsulation.
        freeCompilerArgs.add("-Xnested-type-aliases")
    }
}

idea {
    module {
        sequenceOf("idea-sandbox", "out", ".intellijPlatform").map {
            file(it)
        }.filter {
            it.exists()
        }.forEach {
            excludeDirs.add(it)
        }
    }
}

sourceSets {
    named("main") {
        java.srcDirs("src")
        kotlin.srcDirs("src", "src/main/kotlin")
        resources.srcDirs("resources")
    }
    named("test") {
        java.srcDir("test")
        kotlin.srcDirs("test", "src/test/kotlin")
    }
}

evaluationDependsOn(":examples")
val examplesTestOutput = project(":examples").extensions.getByType<SourceSetContainer>()["test"].output

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
}

// The 2026.2 test framework ships inline functions compiled for JVM 25, so tests must target 25.
// Production code stays on 17 to keep pluginSinceBuild = 233 working.
val testJavaVersion = JavaLanguageVersion.of(25)
tasks.named<JavaCompile>("compileTestJava") {
    javaCompiler = javaToolchains.compilerFor { languageVersion = testJavaVersion }
}
tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile>("compileTestKotlin") {
    kotlinJavaToolchain.toolchain.use(javaToolchains.launcherFor { languageVersion = testJavaVersion })
}
tasks.test {
    systemProperty("file.encoding", "UTF-8")
    systemProperty("line.separator", "\n")
    useJUnitPlatform()
    dependsOn(":examples:testClasses")
}

// Configure project's dependencies
repositories {
    mavenCentral()

    // IntelliJ Platform Gradle Plugin Repositories Extension - read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-repositories-extension.html
    intellijPlatform {
        defaultRepositories()
    }
}

// Dependencies are managed with Gradle version catalog - read more: https://docs.gradle.org/current/userguide/platforms.html#sub:version-catalog
dependencies {
    implementation(libs.annotations)
    implementation(libs.jsr305)
    implementation(libs.jackson.dataformat.toml)
    implementation(examplesTestOutput)

    testRuntimeOnly(libs.junit.jupiter.engine)
    testImplementation(libs.junit.jupiter.api)
    testImplementation(libs.junit.jupiter.params)
    testImplementation(libs.junit.pioneer)
    testImplementation(libs.junit.vintage.engine)
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.3")
    pitest("com.arcmutate:pitest-kotlin-plugin:1.5.0")
    implementation(libs.kodein.di.conf)

    // IntelliJ Platform Gradle Plugin Dependencies Extension - read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-dependencies-extension.html
    intellijPlatform {
        create(providers.gradleProperty("platformType"), providers.gradleProperty("platformVersion"))

        // Plugin Dependencies. Uses `platformBundledPlugins` property from the gradle.properties file for bundled IntelliJ Platform plugins.
        bundledPlugins(providers.gradleProperty("platformBundledPlugins").map { it.split(',') })

        // Plugin Dependencies. Uses `platformPlugins` property from the gradle.properties file for plugin from JetBrains Marketplace.
        plugins(providers.gradleProperty("platformPlugins").map { it.split(',') })
        testFramework(TestFrameworkType.JUnit5)
        testFramework(TestFrameworkType.Plugin.Java)
        testFramework(TestFrameworkType.Platform)
        testFramework(TestFrameworkType.Metrics)
        testFramework(TestFrameworkType.Starter)
    }
}

pitest {
    targetClasses.set(setOf("com.example.*"))
    targetTests.set(setOf("com.example.*"))
    pitestVersion.set("1.21.0")
    features.set(setOf("+KOTLIN", "+KOTLIN_EXTRA"))
}

// Configure IntelliJ Platform Gradle Plugin - read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-extension.html
intellijPlatform {
    sandboxContainer = rootProject.layout.buildDirectory.dir("../idea-sandbox")
    pluginConfiguration {
        version = providers.gradleProperty("pluginVersion")

        // Extract the <!-- Plugin description --> section from README.md and provide for the plugin's manifest
        description = providers.fileContents(layout.projectDirectory.file("README.md")).asText.map {
            val start = "<!-- Plugin description -->"
            val end = "<!-- Plugin description end -->"

            with(it.lines()) {
                if (!containsAll(listOf(start, end))) {
                    throw GradleException("Plugin description section not found in README.md:\n$start ... $end")
                }
                subList(indexOf(start) + 1, indexOf(end)).joinToString("\n").let(::markdownToHTML)
            }
        }

        val changelog = project.changelog // local variable for configuration cache compatibility
        // Get the latest available change notes from the changelog file
        changeNotes = providers.gradleProperty("pluginVersion").map { pluginVersion ->
            with(changelog) {
                renderItem(
                    (getOrNull(pluginVersion) ?: getUnreleased())
                        .withHeader(false)
                        .withEmptySections(false),
                    Changelog.OutputType.HTML,
                )
            }
        }

        ideaVersion {
            sinceBuild = providers.gradleProperty("pluginSinceBuild")
            untilBuild = providers.gradleProperty("pluginUntilBuild")
        }
    }

    signing {
        certificateChain = providers.environmentVariable("CERTIFICATE_CHAIN")
        privateKey = providers.environmentVariable("PRIVATE_KEY")
        password = providers.environmentVariable("PRIVATE_KEY_PASSWORD")
    }

    publishing {
        token = providers.environmentVariable("PUBLISH_TOKEN")
        // The pluginVersion is based on the SemVer (https://semver.org) and supports pre-release labels, like 2.1.7-alpha.3
        // Specify pre-release label to publish the plugin in a custom Release Channel automatically. Read more:
        // https://plugins.jetbrains.com/docs/intellij/deployment.html#specifying-a-release-channel
        channels = providers.gradleProperty("pluginVersion").map { listOf(it.substringAfter('-', "").substringBefore('.').ifEmpty { "default" }) }
    }

    pluginVerification {
        ides {
            recommended()
        }
    }
}

// Configure Gradle Changelog Plugin - read more: https://github.com/JetBrains/gradle-changelog-plugin
changelog {
    groups.empty()
    repositoryUrl = providers.gradleProperty("pluginRepositoryUrl")
}

// Configure Gradle Kover Plugin - read more: https://github.com/Kotlin/kotlinx-kover#configuration
kover {
    reports {
        total {
            xml {
                onCheck = true
            }
        }
    }
}

tasks {
    wrapper {
        gradleVersion = providers.gradleProperty("gradleVersion").get()
    }

    publishPlugin {
        dependsOn(patchChangelog)
    }

    processResources {
        dependsOn(":examples:testClasses")
        from("examples/data") {
            into("data")
        }
        from(examplesTestOutput.classesDirs)
    }
}

intellijPlatformTesting {
    runIde {
        register("runIdeForUiTests") {
            task {
                jvmArgumentProviders += CommandLineArgumentProvider {
                    listOf(
                        "-Drobot-server.port=8082",
                        "-Dide.mac.message.dialogs.as.sheets=false",
                        "-Djb.privacy.policy.text=<!--999.999-->",
                        "-Djb.consents.confirmation.enabled=false",
                    )
                }
            }

            plugins {
                robotServerPlugin()
            }
        }
    }
}

tasks.withType<Copy> {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}
tasks.jar {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}


fun getPropertiesFile(): File = file("gradle.properties")

fun readProperties(file: File): Properties {
    val properties = Properties()
    file.inputStream().use { inputStream: InputStream ->
        properties.load(inputStream)
    }
    return properties
}

tasks.register("patchChangelogWithLastCommitMsg") {
    doLast {
        val commitMsg = ProcessBuilder("git", "log", "-1", "--pretty=%B")
            .redirectErrorStream(true)
            .start()
            .inputStream.bufferedReader().readText().trim()
        println("commitMsg = $commitMsg")

        val patchTask = tasks.named("patchChangelog", PatchChangelogTask::class.java).get()
        patchTask.releaseNote = commitMsg
        patchTask.outputs.upToDateWhen {
            false
        }
        patchTask.actions.forEach { action ->
            action.execute(patchTask)
        }
    }
}

tasks.register("minorRelease") {
    doLast {
        fun readVersion(properties: Properties): String =
            properties.getProperty("pluginVersion") ?: throw GradleException("pluginVersion not found in gradle.properties")
        fun incrementMinorVersion(version: String): String {
            val versionParts = version.split('.').toMutableList()
            if (versionParts.size != 3) {
                throw GradleException("pluginVersion must have three parts separated by dots")
            }
            val minorPart = versionParts[1].toIntOrNull() ?: throw GradleException("Second part of pluginVersion is not a number")
            versionParts[1] = (minorPart + 1).toString()
            return versionParts.joinToString(".")
        }
        val propertiesFile = getPropertiesFile()
        val properties = readProperties(propertiesFile)

        val version = readVersion(properties)
        val newVersion = incrementMinorVersion(version)

        propertiesFile.writeText(propertiesFile.readText().replace(version, newVersion))
        println("Updated pluginVersion to $newVersion")
    }
}

tasks.register("canaryRelease") {
    doLast {
        fun saveProperties(file: File, properties: Properties) {
            file.writer().use { writer: Writer ->
                properties.store(writer, null)
            }
        }
        val propertiesFile = getPropertiesFile()
        val properties = readProperties(propertiesFile)

        val timestamp = Instant.now().toEpochMilli()
        val major = (timestamp / 1000000000) % 1000
        val minor = (timestamp / 1000000) % 1000
        val patch = (timestamp / 1000) % 1000
        val newVersion = "$major.$minor.$patch-canary"

        properties.setProperty("pluginVersion", newVersion)
        saveProperties(propertiesFile, properties)

        println("Updated pluginVersion to $newVersion")
    }
}


configurations.all {
    resolutionStrategy.cacheDynamicVersionsFor(14, "days")
}
