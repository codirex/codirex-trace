plugins {
    alias(libs.plugins.android.application)
}

val signingProperties = listOf(
    "CODIREX_STORE_FILE",
    "CODIREX_STORE_PASSWORD",
    "CODIREX_KEY_ALIAS",
    "CODIREX_KEY_PASSWORD"
).associateWith { key ->
    providers.gradleProperty(key).orNull
}

val hasValidSigningProps = signingProperties.values.all {
    !it.isNullOrBlank()
}

// Single source of truth: APP_VERSION_NAME in gradle.properties (MAJOR.MINOR.PATCH[-suffix]).
val appVersionName = providers.gradleProperty("APP_VERSION_NAME").get()
val appVersionCode = appVersionName.substringBefore('-').split('.').let { parts ->
    require(parts.size == 3 && parts.all { it.toIntOrNull() != null }) {
        "APP_VERSION_NAME must look like MAJOR.MINOR.PATCH, was '$appVersionName'"
    }
    parts[0].toInt() * 1_000_000 + parts[1].toInt() * 1_000 + parts[2].toInt()
}

android {
    namespace = "org.codirex.trace.viewer"
    compileSdk = 37
    
    defaultConfig {
        applicationId = "org.codirex.trace.viewer"
        minSdk = 23
        targetSdk = 37  
        versionCode = appVersionCode
        versionName = appVersionName
        
        vectorDrawables { 
            useSupportLibrary = true
        }
    }
    
    signingConfigs {
        if (hasValidSigningProps) {
            create("release") {
                storeFile = file(signingProperties.getValue(
                    "CODIREX_STORE_FILE"
                )!!)

                storePassword = signingProperties.getValue(
                    "CODIREX_STORE_PASSWORD"
                )!!

                keyAlias = signingProperties.getValue(
                    "CODIREX_KEY_ALIAS"
                )!!

                keyPassword = signingProperties.getValue(
                    "CODIREX_KEY_PASSWORD"
                )!!
            }
        }
    }
    
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17 
        targetCompatibility = JavaVersion.VERSION_17 
    }

    buildTypes {
        release {
            if (hasValidSigningProps) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        viewBinding = true
        dataBinding = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            // android.* classes are stubs on the JVM; the tested code only touches them in passing.
            isReturnDefaultValues = true
        }
    }
}

dependencies {
    implementation(project(":trace-sdk"))
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.android.material)
    implementation(libs.androidx.room.runtime)
    annotationProcessor(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    // The org.json in android.jar is a stub on the JVM; the real library lets filters and fields be tested.
    testImplementation(libs.json)
}
