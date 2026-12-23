plugins {
    id("org.jetbrains.kotlin.multiplatform")
}

kotlin {
    js(IR) {
        moduleName = "JaklingkoWeb3D"
        browser {
            commonWebpackConfig {
                outputFileName = "JaklingkoWeb3D.js"
                cssSupport {
                    enabled.set(true)
                }
            }
        }
        binaries.executable()
    }

    sourceSets {
        val jsMain by getting {
            dependencies {
                implementation(npm("three", "0.169.0"))
            }
        }
    }
}
