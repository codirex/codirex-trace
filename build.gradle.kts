import com.vanniktech.maven.publish.MavenPublishBaseExtension

// AGP 9 compiles Kotlin itself and refuses the `org.jetbrains.kotlin.android` plugin.
// It takes the compiler from the kotlin-gradle-plugin jar on this classpath, so this
// is where the Kotlin version is pinned. Code On The Go injects the on-device Maven
// repo here so it resolves offline.
buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.3.21")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.vanniktech.publish) apply false
}

tasks.register<Delete>("clean") {
    delete(rootProject.layout.buildDirectory)
}


// Shared Maven Central configuration for :trace-sdk and :trace-gradle-plugin.
// Credentials/signing come from ~/.gradle/gradle.properties (never from the repo).
subprojects {
    plugins.withId("com.vanniktech.maven.publish") {
        extensions.configure<MavenPublishBaseExtension> {
            publishToMavenCentral()
            signAllPublications()

            val repoUrl = providers.gradleProperty("REPO_URL").get()
            pom {
                url.set(repoUrl)
                inceptionYear.set("2026")
                licenses {
                    license {
                        name.set("The Apache License, Version 2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                        distribution.set("repo")
                    }
                }
                developers {
                    developer {
                        id.set(providers.gradleProperty("DEV_ID").get())
                        name.set(providers.gradleProperty("DEV_NAME").get())
                        url.set(providers.gradleProperty("DEV_URL").get())
                    }
                }
                scm {
                    url.set(repoUrl)
                    connection.set("scm:git:$repoUrl.git")
                    developerConnection.set("scm:git:ssh://git@${repoUrl.removePrefix("https://")}.git")
                }
            }
        }
    }
}
