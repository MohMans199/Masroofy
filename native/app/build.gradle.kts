import java.util.Properties
plugins {
    id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}
// خدمات Google/Firebase تتفعّل فقط لما google-services.json يتحط في app/
if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")

// مصدر واحد للنسخة: ../version.properties (بيتحدّث بـ tools/bump.js)
val ver = Properties().apply { val f = rootProject.file("../version.properties"); if (f.exists()) f.inputStream().use { load(it) } }

val ks = Properties().apply { val f = rootProject.file("keystore.properties"); if (f.exists()) f.inputStream().use { load(it) } }

android {
    namespace = "dev.masroofy.app"
    compileSdk = 34
    defaultConfig {
        applicationId = "dev.workers.mohamedmansour123123123.masroofy.twa"   // نفس هوية الـAPK القديم لتحديثه
        minSdk = 26; targetSdk = 34
        versionCode = (ver.getProperty("androidVersionCode") ?: "1003").toInt()   // لازم يكبر مع كل نسخة
        versionName = ver.getProperty("androidVersionName") ?: "2.0.0-alpha4"
        buildConfigField("String", "UPDATE_URL", "\"" + (ver.getProperty("siteUrl") ?: "").trim().let { if (it.isEmpty()) "" else "$it/android-latest.json" } + "\"")
    }
    signingConfigs {
        if (ks.isNotEmpty()) create("release") {
            storeFile = rootProject.file(ks.getProperty("storeFile")); storePassword = ks.getProperty("storePassword")
            keyAlias = ks.getProperty("keyAlias"); keyPassword = ks.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true; isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (ks.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    testOptions { unitTests { isIncludeAndroidResources = true } }
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    implementation(project(":core"))
    val bom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(bom)
    implementation("androidx.compose.material3:material3"); implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview"); implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.2"); implementation("androidx.navigation:navigation-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6"); implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.core:core-ktx:1.13.1")   // FileProvider لملف التحديث
    implementation("androidx.room:room-runtime:2.6.1"); implementation("androidx.room:room-ktx:2.6.1"); ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.credentials:credentials:1.3.0"); implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation(platform("com.google.firebase:firebase-bom:33.4.0"))
    implementation("com.google.firebase:firebase-auth-ktx"); implementation("com.google.firebase:firebase-firestore-ktx")
    debugImplementation("androidx.compose.ui:ui-tooling")
    // اختبارات الرسم (Robolectric) اللي بتطلّع صورة للشاشة من غير محاكي — مش بتتحط في الـAPK.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation(bom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.compose.ui:ui-test-manifest")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
