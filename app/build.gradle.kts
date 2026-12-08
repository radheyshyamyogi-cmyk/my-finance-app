plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
}

android {
    namespace = "com.radheyshyam.myfinancepersonal"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.radheyshyam.myfinancepersonal"
        minSdk = 26
        targetSdk = 35
        versionCode = 11
        versionName = "5.2.0"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    val ownerPhone = System.getenv("FINANCE_OWNER_PHONE_NUMBER") ?: ""
    buildTypes {
        debug {
            buildConfigField("String", "OWNER_PHONE_NUMBER", "\"$ownerPhone\"")
        }
        release {
            buildConfigField("String", "OWNER_PHONE_NUMBER", "\"$ownerPhone\"")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    implementation("com.google.firebase:firebase-firestore")

    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
}
