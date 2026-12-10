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
        // Alleen om de updatemelding te bekijken: ./gradlew assemblePlayProef -PfakeUpdate=true
        buildConfigField("boolean", "FAKE_UPDATE", (project.findProperty("fakeUpdate") == "true").toString())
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

    // Alleen nog de Play-versie (veiligheidsreview, N-03). De GitHub-versie met eigen updater is opgeheven;
    // de releases op GitHub verwijzen naar de Play Store. Ondertekening: de uploadsleutel als scripts/maak-play.sh
    // het wachtwoord doorgeeft, anders de eigen release-sleutel (dezelfde die Google gebruikt, zodat een versie van
    // scripts/op-tablet.sh over de Play-versie heen past).
    flavorDimensions += "winkel"
    productFlavors {
        create("play") {
            dimension = "winkel"
            isDefault = true
            signingConfig = when {
                System.getenv("ZF_UPLOAD_PASSWORD") != null -> signingConfigs.getByName("upload")
                signingProps.isNotEmpty() -> signingConfigs.getByName("release")
                else -> null
            }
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
    // Vraagt de Play Store of er een nieuwere versie is (updatemelding); installeren doet de Play Store zelf.
    implementation(libs.play.app.update)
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

// Een releaseversie zonder sleutel bouwen faalt meteen, in plaats van stilletjes een onondertekende app op te
// leveren (veiligheidsreview, L-02).
val releaseSigned = System.getenv("ZF_UPLOAD_PASSWORD") != null || signingProps.isNotEmpty()
// Ook de testschakelaar voor de updatemelding (-PfakeUpdate) hoort nooit in een release (hertoets, R-03).
val fakeUpdate = project.findProperty("fakeUpdate") == "true"
tasks.configureEach {
    if (name in setOf("assemblePlayRelease", "bundlePlayRelease", "packagePlayRelease")) {
        if (!releaseSigned) {
            val msg = "Geen ondertekening: zet signing/keystore.properties neer of gebruik scripts/maak-play.sh."
            doFirst { throw GradleException(msg) }
        }
        if (fakeUpdate) {
            val msg = "-PfakeUpdate is alleen voor een testversie (assemblePlayProef), niet voor een release."
            doFirst { throw GradleException(msg) }
        }
    }
}

// Vaste versies van alles wat echt in de app zit (app/gradle.lockfile), zodat CI die met OSV-Scanner kan nalopen
// op bekende lekken (hertoets L-02). Na het bijwerken van een bibliotheek vernieuwen met:
// ./gradlew :app:dependencies --configuration playReleaseRuntimeClasspath --write-locks
configurations.configureEach {
    if (name == "playReleaseRuntimeClasspath") resolutionStrategy.activateDependencyLocking()
}
