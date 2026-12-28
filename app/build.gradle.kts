plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.billtill.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.billtill.app"
        minSdk = 24
        targetSdk = 34
        // Android won't install a lower versionCode over a higher one, which
        // stops an older APK, with an older database, going over a newer one.
        // CI numbers each build by its run number; a local build gets 100, so
        // it can't replace a CI build. Run numbers start again if the workflow
        // file is renamed or recreated: raise the 100 then.
        versionCode = 100 + (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0)
        versionName = "1.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        getByName("debug") {
            // Fixed, checked-in debug keystore so every CI build is signed
            // with the SAME key. Without this, each GitHub Actions run
            // generates a random throwaway debug key, and Android then
            // refuses to install an "update" signed with a different key
            // than what's already on the phone ("package conflicts with
            // an existing package") — forcing a full uninstall/reinstall
            // (and data loss) on every single update.
            storeFile = file("../keystore/billtill-debug.keystore")
            storePassword = "billtill123"
            keyAlias = "billtill"
            keyPassword = "billtill123"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            // The same key as the debug build, so this installs over it and keeps the data.
            signingConfig = signingConfigs.getByName("debug")
            // Off: shrinking could break what Gson reads by name (backups).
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

    // For the upgrade test: the committed schema files of older versions.
    sourceSets {
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }

    buildFeatures {
        compose = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

// Room writes each database version's tables here; the file is committed, so a
// schema change shows up in the diff.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.4")
    implementation("androidx.activity:activity-compose:1.9.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3:1.2.1")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.navigation:navigation-compose:2.7.7")

    // Room (local database only — no account, no network)
    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    // JSON for local backup/restore export files
    implementation("com.google.code.gson:gson:2.11.0")

    // Bill designer templates
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    // QR codes on bills (the same library the barcode scanner is built on)
    implementation("com.google.zxing:core:3.4.1")

    // Barcode scanning via the camera — a self-contained scanner Activity,
    // no Google Play Services / ML Kit account or network call involved.
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")

    // Photo picker for product photos (no custom permission needed on
    // Android 13+; falls back to the legacy picker on older versions).
    implementation("androidx.activity:activity-ktx:1.9.1")

    // Password-protected (AES) zip for exported reports — a pure-Java
    // library, no native code, works fine on Android.
    implementation("net.lingala.zip4j:zip4j:2.11.5")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.room:room-testing:2.6.1")
}
