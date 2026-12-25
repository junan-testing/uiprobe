plugins {
    id("com.android.application")
}

android {
    namespace = "com.jobmate.uiprobe"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.jobmate.uiprobe"
        minSdk = 26
        targetSdk = 34
        versionCode = 21
        versionName = "2.11.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
