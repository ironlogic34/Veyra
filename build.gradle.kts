// AGP 9 has built-in Kotlin, so there is no org.jetbrains.kotlin.android plugin here.
// The Compose compiler plugin version must be >= the Kotlin version AGP uses (2.2.10 for AGP 9.0).
plugins {
    id("com.android.application") version "9.0.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
}
