// Top-level build file. Plugin versions are pinned here; the app module
// applies them. CI (see ../.github/workflows/build-android.yml) generates the
// Gradle wrapper with Gradle 8.9, which matches AGP 8.7.x.
plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
}
