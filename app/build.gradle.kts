import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlinx.serialization)
    alias(libs.plugins.realm)
}

val splitApks = !project.hasProperty("noSplits")
val abiFilterList = (properties["ABI_FILTERS"] as? String)?.split(';').orEmpty()
val abiCodes = mapOf("armeabi-v7a" to 1, "arm64-v8a" to 2, "x86" to 3, "x86_64" to 4)

// Find Music settings, read from local.properties, then Gradle properties, then the environment.
// See docs/find-music.md.
val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

fun findMusicSetting(property: String, environmentVariable: String): String? =
    localProperties.getProperty(property)
        ?: findProperty(property) as? String
        ?: System.getenv(environmentVariable)

fun stringLiteral(value: String?) =
    "\"${value.orEmpty().trim().replace("\\", "\\\\").replace("\"", "\\\"")}\""

fun booleanLiteral(value: String?) = (value?.trim()?.toBooleanStrict() ?: true).toString()

android {
    namespace = "com.dn0ne.player"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.shaundalco.music"
        minSdk = 24
        targetSdk = 35
        versionCode = 1_002_000
        versionName = "1.2.0"

        if (splitApks) {
            splits {
                abi {
                    isEnable = true
                    reset()
                    include("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
                    isUniversalApk = true
                }
            }
        } else {
            ndk {
                abiFilters.addAll(abiFilterList)
            }
        }

        buildConfigField(
            "String",
            "JAMENDO_CLIENT_ID",
            stringLiteral(findMusicSetting("jamendo.clientId", "JAMENDO_CLIENT_ID"))
        )
        buildConfigField(
            "String",
            "AUDIUS_API_KEY",
            stringLiteral(findMusicSetting("audius.apiKey", "AUDIUS_API_KEY"))
        )
        buildConfigField(
            "String",
            "YOUTUBE_API_KEY",
            stringLiteral(findMusicSetting("youtube.apiKey", "YOUTUBE_API_KEY"))
        )
        buildConfigField(
            "boolean",
            "JAMENDO_DOWNLOADS_ENABLED",
            booleanLiteral(findMusicSetting("jamendo.downloadsEnabled", "JAMENDO_DOWNLOADS_ENABLED"))
        )
        buildConfigField(
            "boolean",
            "AUDIUS_DOWNLOADS_ENABLED",
            booleanLiteral(findMusicSetting("audius.downloadsEnabled", "AUDIUS_DOWNLOADS_ENABLED"))
        )

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    androidComponents {
        onVariants { variant ->
            variant.outputs.forEach { output ->
                val name =
                    if (splitApks) {
                        output.filters
                            .find {
                                it.filterType ==
                                        com.android.build.api.variant.FilterConfiguration.FilterType.ABI
                            }
                            ?.identifier
                    } else {
                        abiFilterList.firstOrNull()
                    }

                val baseAbiCode = abiCodes[name]

                if (baseAbiCode != null) {
                    output.versionCode.set(baseAbiCode + (output.versionCode.getOrElse(0)))
                }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = false
            isCrunchPngs = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    applicationVariants.all {
        outputs.all {
            (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl).outputFileName =
                "music-${defaultConfig.versionName}-${name}.apk"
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
        compose = true
        buildConfig = true
    }

    // Device tests use the same audio files as unit tests
    sourceSets["androidTest"].resources.srcDir("src/test/resources")

    testOptions {
        // Lets unit tests run code that writes to the Android log
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        // yt-dlp's Python runtime and FFmpeg are executables shipped as native libraries,
        // so they have to be extracted to disk at install time
        jniLibs.useLegacyPackaging = true
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

tasks.withType<com.android.build.gradle.internal.tasks.CompileArtProfileTask> {
    enabled = false
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)

    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.material.icons)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(platform(libs.koin.bom))
    implementation(libs.koin.androidx.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil)
    implementation(libs.coil.network.ktor3)
    implementation(libs.kmpalette.core)
    implementation(libs.materialkolor)
    implementation(libs.jaudiotagger)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.realm.library.base)
    implementation(libs.reorderable)
    implementation(libs.scrollbars)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.youtubedl.android.library)
    implementation(libs.youtubedl.android.ffmpeg)

    testImplementation(libs.ktor.client.mock)
}