import com.vanniktech.maven.publish.SonatypeHost

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("com.vanniktech.maven.publish")
}

val libraryGroup = providers.gradleProperty("dynapinsGroup").get()
val libraryArtifact = providers.gradleProperty("dynapinsArtifact").get()
val libraryVersion = providers.gradleProperty("dynapinsVersion").get()
val repoUrl = providers.gradleProperty("dynapinsRepoUrl").get()

android {
    namespace = "com.freecats.dynapins"
    compileSdk = 35

    defaultConfig {
        minSdk = 23
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
    }
}

dependencies {
    api("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.nimbusds:nimbus-jose-jwt:9.40")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")

    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}

mavenPublishing {
    coordinates(libraryGroup, libraryArtifact, libraryVersion)
    publishToMavenCentral(SonatypeHost.CENTRAL_PORTAL)

    // Signing is required by Maven Central. Keep local builds working without keys;
    // CI/signing machines provide the standard signingInMemoryKey* properties.
    if (providers.gradleProperty("signingInMemoryKey").isPresent) {
        signAllPublications()
    }

    pom {
        name.set("Dynapins Android")
        description.set(providers.gradleProperty("dynapinsDescription").get())
        url.set(repoUrl)
        licenses {
            license {
                name.set("MIT License")
                url.set("https://opensource.org/licenses/MIT")
            }
        }
        developers {
            developer {
                id.set("Free-cat")
                name.set("Artem Melnikov")
            }
        }
        scm {
            connection.set("scm:git:$repoUrl.git")
            url.set(repoUrl)
        }
    }
}
