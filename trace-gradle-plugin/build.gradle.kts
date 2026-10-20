plugins {
    `java-gradle-plugin`
    alias(libs.plugins.vanniktech.publish)
}

val pluginGroup = providers.gradleProperty("GROUP").get()
val pluginVersion = providers.gradleProperty("VERSION_NAME").get()

group = pluginGroup
version = pluginVersion

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

gradlePlugin {
    plugins {
        create("trace") {
            id = "org.codirex.trace"
            implementationClass = "org.codirex.trace.gradle.TracePlugin"
            displayName = "Codirex Trace"
            description = "Adds the Codirex Trace SDK to debug builds of Android applications."
        }
    }
}

// Bakes the SDK coordinates (same group/version as the plugin) into the plugin jar.
tasks.processResources {
    inputs.property("sdkGroup", pluginGroup)
    inputs.property("sdkVersion", pluginVersion)
    expand(mapOf("sdkGroup" to pluginGroup, "sdkVersion" to pluginVersion))
}

mavenPublishing {
    coordinates(
        groupId = pluginGroup,
        artifactId = "trace-gradle-plugin",
        version = pluginVersion,
    )
    pom {
        name.set("Codirex Trace Gradle Plugin")
        description.set("Adds the Codirex Trace SDK to debug builds of Android applications.")
    }
}
