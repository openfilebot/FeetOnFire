// The Android app is a build of its own, so that the core builds and tests without the Android SDK.
pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "feetonfire-app"
