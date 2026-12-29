
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

providers.environmentVariable("TWENTYFOURSEVEN_ANDROID_BUILD_DIR")
    .orNull
    ?.let { layout.buildDirectory.set(file(it)) }

val uploadStoreFile = providers.environmentVariable("TWENTYFOURSEVEN_UPLOAD_STORE_FILE").orNull
val uploadStorePassword = providers.environmentVariable("TWENTYFOURSEVEN_UPLOAD_STORE_PASSWORD").orNull
val uploadKeyAlias = providers.environmentVariable("TWENTYFOURSEVEN_UPLOAD_KEY_ALIAS").orNull
val uploadKeyPassword = providers.environmentVariable("TWENTYFOURSEVEN_UPLOAD_KEY_PASSWORD").orNull
val uploadSigningValues = listOf(uploadStoreFile, uploadStorePassword, uploadKeyAlias, uploadKeyPassword)
val hasAnyUploadSigningValue = uploadSigningValues.any { !it.isNullOrBlank() }
val hasCompleteUploadSigning = uploadSigningValues.all { !it.isNullOrBlank() }
val sourceRevision = providers.environmentVariable("TWENTYFOURSEVEN_SOURCE_REVISION")
    .orNull
    ?.trim()
    ?.takeIf { it.matches(Regex("[0-9a-f]{40}")) }
    ?: "unverified"

require(!hasAnyUploadSigningValue || hasCompleteUploadSigning) {
    "Incomplete Play upload signing environment. Supply all four TWENTYFOURSEVEN_UPLOAD_* values or none."
}

android {
    namespace = "com.codeframe78.twentyfourseven.player"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.codeframe78.twentyfourseven.player"
        minSdk = 26
        targetSdk = 36
        versionCode = 23
        versionName = "1.0.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["appLabel"] = "24Seven.FM Player"
        manifestPlaceholders["buildRevision"] = sourceRevision
    }
    buildFeatures { compose = true }
    signingConfigs {
        if (hasCompleteUploadSigning) {
            create("playUpload") {
                storeFile = file(uploadStoreFile!!)
                storePassword = uploadStorePassword
                keyAlias = uploadKeyAlias
                keyPassword = uploadKeyPassword
            }
        }
    }
    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            manifestPlaceholders["appLabel"] = "24Seven.FM Player (Debug)"
        }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            if (hasCompleteUploadSigning) {
                signingConfig = signingConfigs.getByName("playUpload")
            }
        }
    }
    // The instrumented smiley tests render the same station files the unit tests read.
    sourceSets {
        getByName("androidTest") { assets.directories.add("src/test/resources") }
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}


dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.06.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.browser:browser:1.10.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.media3:media3-common:1.10.1")
    implementation("androidx.media3:media3-exoplayer:1.10.1")
    implementation("androidx.media3:media3-session:1.10.1")
    implementation("androidx.mediarouter:mediarouter:1.8.1")
    implementation("com.google.android.gms:play-services-cast-framework:22.3.1")
    implementation("org.jsoup:jsoup:1.22.2")
    implementation("com.caverock:androidsvg-aar:1.4")
    implementation("io.coil-kt.coil3:coil-compose:3.4.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.4.0")
    implementation("io.coil-kt.coil3:coil-gif:3.4.0")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20251224")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:core-ktx:1.7.0")
    androidTestImplementation("androidx.test.ext:junit-ktx:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
