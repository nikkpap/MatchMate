plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val sharedDir = layout.buildDirectory.dir("generated/matchmate")
val shareSources by tasks.registering(Sync::class) {
    from(rootProject.file("app/src/main/java/gr/matchbell/app")) {
        include("Feed.kt","Models.kt","Scores.kt","Programme.kt")
    }
    into(sharedDir)
}
android {
    namespace = "gr.matchbell.watch"
    compileSdk = 35
    defaultConfig {
        applicationId = "gr.matchbell.watch"
        minSdk = 28
        targetSdk = 35
        versionCode = providers.gradleProperty("appVersionCode").orNull?.toIntOrNull() ?: 118
        versionName = providers.gradleProperty("appVersionName").orNull ?: "0.5.1"
    }
    sourceSets["main"].java.srcDir(sharedDir)
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    signingConfigs {
        create("previewTest") {
            storeFile = rootProject.file("app/preview-test.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        release { signingConfig = signingConfigs.getByName("previewTest") }
    }
}
tasks.named("preBuild") { dependsOn(shareSources) }
dependencies {
    implementation("org.jsoup:jsoup:1.18.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
