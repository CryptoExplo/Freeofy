plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.compose)
    alias(libs.plugins.ksp)
}

val legalDirectory = layout.buildDirectory.dir("generated/legalAssets").get().asFile
val prepareLegalAssets by tasks.registering(Sync::class) {
    from(rootDir) { include("LICENSE", "NOTICE.md", "LICENSES/*.txt", "extractor/LICENSE") }
    into(legalDirectory)
}
tasks.named("preBuild") { dependsOn(prepareLegalAssets) }

android {
    sourceSets.getByName("main").assets.directories.add(legalDirectory.path)
    namespace = "org.freeofy.player"
    compileSdk = 37
    defaultConfig {
        applicationId = "org.freeofy.player"
        minSdk = 26
        targetSdk = 37
        versionCode = 18
        versionName = "0.1.16"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
    }
    // Omit the Play Console SDK metadata block from F-Droid artifacts.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging.resources.merges += setOf("META-INF/LICENSE*", "META-INF/NOTICE*")
}
ksp { arg("room.schemaLocation", file("schemas").absolutePath) }

configurations.matching { it.name == "releaseRuntimeClasspath" }.configureEach {
    resolutionStrategy.activateDependencyLocking()
}

// Keep Google Play runtimes out of every application variant, including transitive dependencies.
configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group in setOf("com.google.android.gms", "com.google.android.play", "com.google.firebase")) {
            throw GradleException("Freeofy must run independently of Google Play: $requested")
        }
    }
}

dependencies {
    implementation(project(":extractor"))
    implementation(platform(libs.compose.bom))
    implementation(libs.activity)
    implementation(libs.material)
    implementation(libs.lifecycle)
    implementation(libs.datastore)
    implementation(libs.documentfile)
    implementation(libs.room)
    ksp(libs.compiler)
    implementation(libs.player)
    implementation(libs.session)
    implementation(libs.video)
    implementation(libs.okhttp)
    implementation(libs.zxing)
    coreLibraryDesugaring(libs.desugar)
    testImplementation(libs.junit)
    androidTestImplementation(libs.runner)
    androidTestImplementation(libs.android.junit)
    androidTestImplementation(libs.uiautomator)
}
