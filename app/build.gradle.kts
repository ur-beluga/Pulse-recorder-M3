import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import org.gradle.api.GradleException

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.pulse.recorder"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.pulse.recorder"
        minSdk = 26
        targetSdk = 35
        versionCode = 9
        versionName = "1.1.1"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }

    buildFeatures {
        compose = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

val downloadPulseFonts by tasks.registering {
    val fontDir = layout.projectDirectory.dir("src/main/res/font").asFile
    outputs.dir(fontDir)
    doLast {
        fontDir.mkdirs()
        val specs = listOf(
            Triple("Outfit", 500, "outfit_medium.ttf"),
            Triple("Outfit", 600, "outfit_semibold.ttf"),
            Triple("Outfit", 700, "outfit_bold.ttf"),
            Triple("Outfit", 800, "outfit_extrabold.ttf"),
            Triple("Plus Jakarta Sans", 500, "plus_jakarta_sans_medium.ttf"),
            Triple("Plus Jakarta Sans", 600, "plus_jakarta_sans_semibold.ttf"),
            Triple("Plus Jakarta Sans", 700, "plus_jakarta_sans_bold.ttf")
        )
        val missing = specs.filter { (_, _, name) ->
            val f = File(fontDir, name)
            !f.exists() || f.length() < 10_000L
        }
        if (missing.isEmpty()) return@doLast

        fun fetchUrlMap(family: String, weights: List<Int>): Map<Int, String> {
            return try {
                val encFamily = family.replace(" ", "+")
                val wParam = weights.sorted().joinToString(";")
                val cssUrl = "https://fonts.googleapis.com/css2?family=$encFamily:wght@$wParam"
                val conn = URI(cssUrl).toURL().openConnection() as HttpURLConnection
                conn.setRequestProperty("User-Agent", "curl/8.0")
                conn.connectTimeout = 15_000
                conn.readTimeout = 15_000
                val css = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val result = mutableMapOf<Int, String>()
                val blockRegex = Regex("""@font-face\s*\{([^}]+)\}""")
                val weightRegex = Regex("""font-weight:\s*(\d+)""")
                val urlRegex = Regex("""url\((https://[^)]+\.ttf)\)""")
                for (m in blockRegex.findAll(css)) {
                    val body = m.groupValues[1]
                    val w = weightRegex.find(body)?.groupValues?.get(1)?.toIntOrNull() ?: continue
                    val u = urlRegex.find(body)?.groupValues?.get(1) ?: continue
                    if (w !in result) result[w] = u
                }
                result
            } catch (_: Throwable) {
                emptyMap()
            }
        }

        val outfitUrls = fetchUrlMap("Outfit", listOf(500, 600, 700, 800))
        val jakartaUrls = fetchUrlMap("Plus Jakarta Sans", listOf(500, 600, 700))

        for ((family, weight, fileName) in missing) {
            val outFile = File(fontDir, fileName)
            val primaryUrl = if (family == "Outfit") outfitUrls[weight] else jakartaUrls[weight]
            val fallbackUrl = if (family == "Outfit") {
                "https://raw.githubusercontent.com/google/fonts/main/ofl/outfit/Outfit%5Bwght%5D.ttf"
            } else {
                "https://raw.githubusercontent.com/google/fonts/main/ofl/plusjakartasans/PlusJakartaSans%5Bwght%5D.ttf"
            }
            val conn = URI(primaryUrl ?: fallbackUrl).toURL().openConnection() as HttpURLConnection
            conn.setRequestProperty("User-Agent", "curl/8.0")
            conn.connectTimeout = 15_000
            conn.readTimeout = 15_000
            conn.inputStream.use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            }
            if (outFile.length() < 10_000L) {
                throw GradleException("Downloaded font $fileName looks invalid (${outFile.length()} bytes)")
            }
        }
    }
}

tasks.named("preBuild") {
    dependsOn(downloadPulseFonts)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.kotlinx.coroutines.android)

    debugImplementation(libs.androidx.ui.tooling)
}
