// Copie (vendorisée) de usb-serial-for-android 3.9.0 de mik3y, licence MIT (voir LICENSE.txt).
// La bibliothèque n'est publiée que sur JitPack : on garde ses sources ici pour des builds
// reproductibles, sans dépôt Maven supplémentaire. Sources inchangées.
plugins {
    id("com.android.library")
}

android {
    namespace = "com.hoho.android.usbserial"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }

    // Les pilotes CH34x et PL2303 lisent BuildConfig.DEBUG.
    buildFeatures { buildConfig = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.annotation:annotation:1.9.1")
}
