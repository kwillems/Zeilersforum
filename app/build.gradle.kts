import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// De ondertekensleutel staat buiten versiebeheer in signing/keystore.properties.
val signingProps = Properties().apply {
    val f = rootProject.file("signing/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "nl.kwillems.zeilersforum"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "nl.kwillems.zeilersforum"
        minSdk = 26
        targetSdk = 37
        versionCode = 321
        versionName = "3.1.0"
        // Alleen om het updatemechanisme te testen: ./gradlew assembleRelease -PtestVersion=3.0.1
        (project.findProperty("testVersion") as String?)?.let { versionName = it; versionCode = 1 }
        // Waar de app naar nieuwe versies kijkt. Alleen om het updatemechanisme te testen te vervangen door
        // een eigen adres met hetzelfde soort antwoord: -PupdateFeed=http://192.168.1.10:8765/latest.json
        val updateFeed = project.findProperty("updateFeed") as String?
            ?: "https://api.github.com/repos/kwillems/Zeilersforum/releases/latest"
        buildConfigField("String", "UPDATE_FEED", "\"$updateFeed\"")
    }

    signingConfigs {
        create("release") {
            if (signingProps.isNotEmpty()) {
                storeFile = rootProject.file("signing/" + signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
        // Uploadsleutel voor de Play Store. Het wachtwoord staat nergens op schijf: scripts/maak-play.sh vraagt het
        // en geeft het door in ZF_UPLOAD_PASSWORD. Google ondertekent de app daarna opnieuw met de eigen sleutel.
        create("upload") {
            storeFile = rootProject.file("signing/zeilersforum-upload.jks")
            keyAlias = "upload"
            storePassword = System.getenv("ZF_UPLOAD_PASSWORD")
            keyPassword = System.getenv("ZF_UPLOAD_PASSWORD")
        }
    }

    // github: de APK's op GitHub, met de eigen updater. play: de Google Play Store, zonder updater (Google werkt bij)
    // en zonder toestemming om apps te installeren. Zelfde pakketnaam en versienummer.
    flavorDimensions += "winkel"
    productFlavors {
        create("github") {
            dimension = "winkel"
            isDefault = true
            buildConfigField("boolean", "UPDATES", "true")
            if (signingProps.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
        }
        create("play") {
            dimension = "winkel"
            buildConfigField("boolean", "UPDATES", "false")
            if (System.getenv("ZF_UPLOAD_PASSWORD") != null) signingConfig = signingConfigs.getByName("upload")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        // De testversie op de tablet (scripts/op-tablet.sh --test): even snel als de echte app (geoptimaliseerd,
        // met snelheidsprofiel), maar naast de gewone app, met dezelfde pakketnaam en sleutel als de debugversie.
        // Zo vervangt hij een eerdere testversie zonder dat inlog en instellingen verdwijnen.
        create("proef") {
            initWith(getByName("release"))
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-test"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.exifinterface)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.material3.navigation.suite)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.okhttp)
    implementation(libs.jsoup)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}

// Parser-tests gebruiken opgeslagen forumpagina's uit de map in ZF_FIXTURES (niet in versiebeheer).
tasks.withType<Test>().configureEach {
    System.getenv("ZF_FIXTURES")?.let { environment("ZF_FIXTURES", it) }
    System.getenv("ZF_USER")?.let { environment("ZF_USER", it) }
}
