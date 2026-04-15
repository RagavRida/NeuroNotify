plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("maven-publish")
}

android {
    namespace = "com.neuronotify.sdk"
    compileSdk = 34

    defaultConfig {
        minSdk = 21 // Wider reach than the app (which requires 26)
        consumerProguardFiles("consumer-rules.pro")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    // Minimal dependencies — SDK should be lightweight
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.10.1")

    // Testing
    testImplementation("junit:junit:4.13.2")
    testImplementation("io.mockk:mockk:1.13.9")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")
}

// ──────────────────────────────────────────────
// Maven Publishing — For Maven Central / GitHub Packages
// ──────────────────────────────────────────────

afterEvaluate {
    publishing {
        publications {
            create<MavenPublication>("release") {
                from(components["release"])

                groupId = "com.neuronotify"
                artifactId = "sdk"
                version = "1.0.0"

                pom {
                    name.set("NeuroNotify SDK")
                    description.set("AI-powered notification intelligence engine. Context-aware, personality-driven notification management for any app.")
                    url.set("https://github.com/neuronotify/sdk-android")

                    licenses {
                        license {
                            name.set("Commercial License")
                            url.set("https://neuronotify.ai/license")
                        }
                    }

                    developers {
                        developer {
                            id.set("neuronotify")
                            name.set("NeuroNotify")
                            email.set("sdk@neuronotify.ai")
                        }
                    }

                    scm {
                        connection.set("scm:git:github.com/neuronotify/sdk-android.git")
                        url.set("https://github.com/neuronotify/sdk-android")
                    }
                }
            }
        }

        repositories {
            maven {
                name = "GitHubPackages"
                url = uri("https://maven.pkg.github.com/neuronotify/sdk-android")
                credentials {
                    username = project.findProperty("gpr.user") as String? ?: System.getenv("GITHUB_ACTOR")
                    password = project.findProperty("gpr.key") as String? ?: System.getenv("GITHUB_TOKEN")
                }
            }
        }
    }
}
