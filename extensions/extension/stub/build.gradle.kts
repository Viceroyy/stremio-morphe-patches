import com.android.build.api.dsl.LibraryExtension

plugins {
    alias(libs.plugins.android.library)
}

// The app classes the extension calls by name. They only exist at compile time.
configure<LibraryExtension> {
    namespace = "io.github.viceroyy.stremio.extension.stub"
    compileSdk = 37

    defaultConfig {
        minSdk = 24
    }
}
