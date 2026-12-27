import com.android.build.api.dsl.ApplicationExtension

extension {
    name = "extensions/extension.mpe"
}

dependencies {
    compileOnly(project(":extensions:extension:stub"))
    testImplementation(project(":extensions:extension:stub"))
    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.json) // Android's own is only a stub in local tests.
}

configure<ApplicationExtension> {
    namespace = "io.github.viceroyy.stremio.extension"

    defaultConfig {
        minSdk = 24 // Same as the app.
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}
