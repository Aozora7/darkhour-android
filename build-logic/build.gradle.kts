plugins {
    `kotlin-dsl`
}

gradlePlugin {
    plugins {
        register("playPublish") {
            id = "darkhour.play-publish"
            implementationClass = "one.aozora.darkhour.buildlogic.PlayPublishPlugin"
        }
    }
}

dependencies {
    compileOnly(libs.android.gradle.api)
    implementation(libs.google.androidpublisher)
    implementation(libs.google.auth.oauth2)
    testImplementation(libs.junit)
}
