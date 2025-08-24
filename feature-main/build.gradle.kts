plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ft4ft8byphone.featuremain"
    compileSdk = 34 // Stelle sicher, dass dies deiner Projekt-compileSdk entspricht

    defaultConfig {
        minSdk = 24 // Stelle sicher, dass dies deiner Projekt-minSdk entspricht
        // targetSdk ist für Libraries nicht notwendig
        // testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" // Kannst du hinzufügen, wenn du Tests in diesem Modul planst
    }

    buildTypes {
        release {
            isMinifyEnabled = false // Oder true, falls du Proguard-Regeln definierst
            // proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }
    buildFeatures {
        compose = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.8" // Stelle sicher, dass dies deiner Compose Compiler Version entspricht
    }
}

dependencies {
    implementation(project(":ft8-encoder"))
    implementation(project(":ft8-decoder"))
    implementation(project(":ft4-encoder"))
    implementation(project(":ft4-decoder"))
    implementation(project(":audio-processing"))
    implementation(project(":protocol-common"))
    // implementation(project(":ui-components")) // Aktiviere diese Zeile, falls du ein ui-components Modul hast und es hier verwenden willst

    implementation("androidx.core:core-ktx:1.12.0") // Verwende die aktuellste stabile Version
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.7.0") // ViewModel
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0") // ViewModel für Compose
    // implementation("androidx.compose.runtime:runtime-livedata:1.6.0") // Falls du LiveData mit Compose verwendest

    // Compose - Stelle sicher, dass diese Versionen mit deinem app-Modul übereinstimmen
    implementation(platform("androidx.compose:compose-bom:2024.02.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3") // Oder androidx.compose.material:material, je nachdem was du nutzt
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Test-Abhängigkeiten (optional, aber empfohlen)
    // testImplementation("junit:junit:4.13.2")
    // androidTestImplementation("androidx.test.ext:junit:1.1.5")
    // androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
    // androidTestImplementation(platform("androidx.compose:compose-bom:2024.02.01"))
    // androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}
