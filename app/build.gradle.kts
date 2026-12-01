plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.accountingapp.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.accountingapp.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        // The Compose runtime calls android.os.Trace; the redraw tests of the screen state run a real composition on the JVM.
        unitTests.isReturnDefaultValues = true
        // The layout tests (Robolectric) draw a screen part with the real text layout and read the resources of the app.
        unitTests.isIncludeAndroidResources = true
        // The Robolectric suite of this module outgrew the 512 MB default heap of the test JVM: late test classes time out while the JVM collects garbage.
        unitTests.all { it.maxHeapSize = "2g" }
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)

    testImplementation(libs.kotlin.test.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
}
