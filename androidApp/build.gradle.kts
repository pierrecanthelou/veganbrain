plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// App Bundle pour Google Play (scripts/construire-android.sh) : la clé d'envoi et l'adresse du serveur viennent de
// ~/.gradle/gradle.properties, remplies par scripts/installer-secrets.sh. Les autres builds s'en passent.
val versionPlay = providers.gradleProperty("veganbrain.version").orNull?.toInt()
fun pourPlay(cle: String): String = requireNotNull(providers.gradleProperty(cle).orNull) {
    "$cle manque : lance scripts/installer-secrets.sh."
}

android {
    namespace = "app.veganbrain.android"
    // Compose ui 1.13.0 (BOM 2026.11.01) exige compileSdk 37.1 : docs/suivi.md, tâche 8.
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        // Identifiant définitif (docs/distribution.md) : Google Play ne permet plus d'en changer après le premier envoi.
        applicationId = "app.veganbrain"
        minSdk = 26
        targetSdk = 36
        versionCode = versionPlay ?: 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    if (versionPlay != null) {
        pourPlay("veganbrain.serveur")
        val secret = pourPlay("veganbrain.cleEnvoiSecret")
        val envoi = signingConfigs.create("envoi") {
            storeFile = file(pourPlay("veganbrain.cleEnvoi"))
            storePassword = secret
            keyAlias = "envoi"
            keyPassword = secret
        }
        buildTypes.named("release") { signingConfig = envoi }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":shared"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.work.runtime)

    // Tests d'écran natif (niveau N, docs/criteres.md:27), sur émulateur : A11-08.
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    // Accessibilité automatisée (niveau A, docs/criteres.md:26) : A11-03, A11-06 (tâche 16).
    androidTestImplementation(libs.compose.ui.test.junit4.accessibility)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    debugImplementation(libs.compose.ui.test.manifest)
}
