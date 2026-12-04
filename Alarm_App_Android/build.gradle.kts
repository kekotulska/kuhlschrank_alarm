// Oberste Build-Datei: hier nur die Plugins bekannt machen, angewendet werden sie in app/build.gradle.kts.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

// Build-Ordner ausserhalb von OneDrive, sonst sperrt OneDrive Dateien und Gradle bricht mit
// «Unable to delete directory» ab. Ziel: <Benutzerordner>/.build/CoolGuard/<Modul>
allprojects {
    layout.buildDirectory.set(file("${System.getProperty("user.home")}/.build/${rootProject.name}/${project.name}"))
}
