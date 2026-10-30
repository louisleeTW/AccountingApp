plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.sqldelight)
}

kotlin {
    jvm()

    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        jvmTest.dependencies {
            implementation(libs.sqldelight.sqlite.driver)
        }
    }
}

sqldelight {
    databases {
        create("AccountingDatabase") {
            packageName.set("com.accountingapp.data.db")
        }
    }
}

// Kotlin Multiplatform has no `test` task. This alias lets `./gradlew :shared:test` run the tests of all targets.
tasks.register("test") {
    group = "verification"
    description = "Runs the tests for all targets (alias of allTests)."
    dependsOn("allTests")
}
