import java.util.Properties

// The Android plugin's own compiler is older than the one foc-cache is built with.
buildscript {
    repositories { google(); mavenCentral() }
    dependencies { classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0") }
}

plugins { id("com.android.application") version "9.3.3" }

val local = Properties().also { p -> file("local.properties").takeIf { it.exists() }?.inputStream()?.use(p::load) }
fun mine(name: String, usual: String = "") = local.getProperty(name)?.trim()?.ifEmpty { null } ?: usual

// `-Pabi=x86_64` (or a comma-separated list) builds one APK per ABI. Without it the APK is universal.
val requestedAbis = providers.gradleProperty("abi").orNull?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()

android {
    splits {
        abi {
            isEnable = requestedAbis != null
            isUniversalApk = false
            reset()
            requestedAbis?.let { include(*it.toTypedArray()) }
        }
    }

    namespace = "feetonfire.app"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "app.feetonfire"
        minSdk = 33
        targetSdk = 37
        // CI passes -PversionCode/-PversionName (run number / release tag); defaults are for local builds.
        versionCode = providers.gradleProperty("versionCode").orNull?.toInt() ?: 1
        versionName = providers.gradleProperty("versionName").orNull ?: "1.0.0"
        // Read by MainActivity from the manifest.
        manifestPlaceholders["walletProject"] = mine("wallet.projectId")
        manifestPlaceholders["indexUrl"] = mine("index.url", "https://rpc.rabdi.db-chain.testnet.arkiv.network")
        manifestPlaceholders["indexKey"] = mine("index.apiKey")
        manifestPlaceholders["reports"] = mine("report.address")
        manifestPlaceholders["unlockCanister"] = mine("unlock.canister", "3gzy3-kaaaa-aaaan-q6y6q-cai")
    }

    // The game itself is the core, taken as source: one module, no library in between.
    sourceSets["main"].kotlin.srcDir("../core/src/main/kotlin")
    sourceSets["main"].assets.srcDir("../../public")

    // Real signing from local.properties, or from FEET_KEYSTORE_* env (CI decodes the secret there).
    fun envOrMine(env: String, prop: String) = System.getenv(env)?.trim()?.ifEmpty { null } ?: mine(prop)
    val key = envOrMine("FEET_KEYSTORE_PATH", "release.store")
    if (key.isNotEmpty()) signingConfigs.create("release") {
        storeFile = file(key)
        storePassword = envOrMine("FEET_KEYSTORE_PASSWORD", "release.storePassword")
        keyAlias = envOrMine("FEET_KEY_ALIAS", "release.key")
        keyPassword = envOrMine("FEET_KEY_PASSWORD", "release.keyPassword")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // No keystore configured (CI without secrets): debug-sign so the APK is installable, never unsigned.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17; isCoreLibraryDesugaringEnabled = true }
    buildFeatures { buildConfig = false }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2") }
    }
}


// One library and what it needs: published content is fetched and kept by foc-cache, and by nothing else.
dependencies {
    val foc = file(providers.gradleProperty("focDir").orElse("../../../foc-local-first-android").get()).resolve("foc-cache/build/outputs/aar/foc-cache-release.aar")
    check(foc.isFile) { "Build the local foc-cache AAR using tools/build.sh first" }
    implementation(files(foc))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.sqlite:sqlite:2.4.0")
    implementation("androidx.sqlite:sqlite-framework:2.4.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
}
