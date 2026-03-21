plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.polarbear"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.polarbear"
        minSdk = 26 // Increased min SDK for modern features
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters.add("arm64-v8a")
        }
    }

    buildTypes {
        release {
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
    buildFeatures {
        compose = true
        viewBinding = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.8"
    }

    // Task to build rust code
    tasks.register<Exec>("buildRust") {
        workingDir = File(project.projectDir, "../../")
        commandLine = listOf("cargo", "build", "--target", "aarch64-linux-android", "--release")
        doFirst {
            println("Building Rust library...")
        }
    }

    // Task to copy the built shared library
    tasks.register<Copy>("copyRustLib") {
        dependsOn("buildRust")
        from(File(project.projectDir, "../../target/aarch64-linux-android/release/liblocaldesktop.so"))
        into(File(project.projectDir, "src/main/jniLibs/arm64-v8a"))
        doLast {
            println("Copied liblocaldesktop.so")
        }
    }

    tasks.whenTaskAdded {
        if (name == "mergeDebugJniLibFolders" || name == "mergeReleaseJniLibFolders") {
            dependsOn("copyRustLib")
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")

    // Compose
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation(platform("androidx.compose:compose-bom:2024.01.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.01.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    // Retrofit / OkHttp for downloading LXC images
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okio:okio:3.6.0")
}
