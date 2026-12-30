plugins {
    id("com.android.application")
}

android {
    namespace = "com.openski.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.openski.android"
        minSdk = 26
        targetSdk = 36
        // The release workflow passes its run number. A PC build is 1, so installing one over a release needs `adb install -r -d`.
        versionCode = System.getenv("OPENSKI_VERSION_CODE")?.toInt() ?: 1
        versionName = "0.1.0"
        testInstrumentationRunner = "com.openski.android.StorageInstrumentation"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
}
