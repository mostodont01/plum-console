plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.mostodont01.console"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.github.mostodont01.console"
        minSdk = 30
        targetSdk = 34
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "0.1.$versionCode"
    }
    val keystore = System.getenv("KEYSTORE_FILE")
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = "plum-console"
            keyPassword = System.getenv("KEYSTORE_PASSWORD")
        }
    }
    buildTypes { release { signingConfig = signingConfigs.findByName("release") } }
    packaging { resources { excludes += "META-INF/versions/**" } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":terminal"))
    implementation("com.github.mwiede:jsch:0.2.21")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.apache.sshd:sshd-core:2.14.0")
    testImplementation("org.slf4j:slf4j-nop:1.7.36")
}
