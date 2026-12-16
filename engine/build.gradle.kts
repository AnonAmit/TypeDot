plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}
kotlin { jvmToolchain(21) }
dependencies {
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    api("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("com.squareup.retrofit2:retrofit:3.0.0")
    testImplementation("com.google.ai.edge.litertlm:litertlm-jvm:0.20.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver3:5.5.1")
    testImplementation("io.mockk:mockk:1.14.13")
}
tasks.test {
    inputs.property("offlineModel", providers.environmentVariable("AUTOKEYBOARD_TEST_MODEL").orElse(""))
}

// The optional desktop LiteRT binary targets Java 25. Android and ordinary tests use JDK 21.
tasks.test {
    if (providers.environmentVariable("AUTOKEYBOARD_TEST_MODEL").isPresent) {
        javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) })
    }
}
