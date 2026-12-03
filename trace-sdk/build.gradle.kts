plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.vanniktech.publish)
}

// Same version the artifact is published with (see VERSION_NAME in gradle.properties).
val sdkVersion = providers.gradleProperty("VERSION_NAME").get()

android {
    namespace = "org.codirex.trace.sdk"
    compileSdk = 36

    defaultConfig {
        minSdk = 21
        consumerProguardFiles("consumer-rules.pro")
        buildConfigField("String", "SDK_VERSION", "\"$sdkVersion\"")
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    testOptions {
        unitTests {
            // android.os.Build and friends are stubs on the JVM; their static fields read as defaults.
            isReturnDefaultValues = true
        }
    }
}

dependencies {
    // Only for TraceTree. compileOnly: the SDK does not bring Timber along; the class is used only by
    // apps that already have Timber, and is never loaded in the others.
    compileOnly(libs.timber)

    testImplementation(libs.junit)
    // The org.json in android.jar is a stub on the JVM; the real library makes the wire format testable.
    testImplementation(libs.json)
}

mavenPublishing {
    coordinates(
        groupId = providers.gradleProperty("GROUP").get(),
        artifactId = "trace-sdk",
        version = providers.gradleProperty("VERSION_NAME").get(),
    )
    pom {
        name.set("Codirex Trace SDK")
        description.set("Streams an Android app's logcat to the Codirex Trace viewer in real time.")
    }
}
