plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    implementation(project(":shared"))
    implementation(project(":core-api"))
    implementation(project(":ai-orchestrator"))
    implementation(libs.bundles.ktor.client)
    implementation(libs.bundles.ktor.server)
    implementation(libs.logback)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotest.assertions.core)
}
