plugins {
    kotlin("jvm") version "2.2.10"
    application
}
kotlin { jvmToolchain(17) }
sourceSets { main { kotlin.srcDir("../app/src/main/java/com/qrlink/app"); kotlin.include("**/OidDetector.kt", "**/OidSurcoDetector.kt", "**/Cifrado.kt", "**/Verificador.kt") } }
dependencies { implementation("org.openpnp:opencv:4.9.0-0") }
application { mainClass.set("VerificadorKt") }
