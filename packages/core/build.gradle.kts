// Kotlin puro: nada de android.* / androidx.* aqui (ver CLAUDE.md §5).
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    // API XmlPullParser: o Android já fornece; nos testes vem do kxml2.
    compileOnly(libs.xmlpull)

    testImplementation(libs.junit)
    testImplementation(libs.kxml2)
    testImplementation(libs.kotlinx.coroutines.test)
}
