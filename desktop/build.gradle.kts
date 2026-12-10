import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.compose")
}

// Misma versión que la app Android: la del archivo VERSION (o -PappVersionName).
val appVersion: String = (findProperty("appVersionName") as String?)
    ?: rootProject.file("VERSION").readText().trim()

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

// Las pantallas son las mismas que en Android: se toman tal cual del módulo app, así que
// cualquier cambio en ellas llega a las dos versiones. Este módulo aporta el resto
// (almacenamiento, ViewModel, tema y ventana) en versión de escritorio.
val sharedUi = tasks.register<Sync>("sharedUi") {
    from("../app/src/main/java/com/agentebolsa/app/ui") {
        include("PortfolioScreen.kt", "AgentScreen.kt", "AskScreen.kt", "SettingsScreen.kt")
    }
    into(layout.buildDirectory.dir("generated/sharedUi"))
}
sourceSets.main { kotlin.srcDir(sharedUi) }

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.jetbrains.compose.material:material-icons-core:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    // Guarda las claves en el almacén del sistema (Administrador de credenciales de Windows,
    // llavero de GNOME/KDE en Linux).
    implementation("com.github.javakeyring:java-keyring:1.0.4")
}

compose.desktop {
    application {
        mainClass = "com.agentebolsa.desktop.MainKt"
        jvmArgs += listOf("-Dfile.encoding=UTF-8")

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Deb)
            packageName = "AgenteBolsa"
            packageVersion = appVersion
            description = "Agente de inversión con IA"
            vendor = "Agente Bolsa"
            copyright = "Agente Bolsa"
            // Módulos de Java que necesita la app (red con TLS, JSON y llavero del sistema).
            modules("java.instrument", "java.management", "java.naming", "java.net.http", "java.sql", "jdk.crypto.ec", "jdk.unsupported")

            windows {
                iconFile.set(project.file("icons/icon.ico"))
                menuGroup = "Agente Bolsa"
                shortcut = true
                menu = true
                dirChooser = true
                // Se instala para el usuario actual: no pide permisos de administrador.
                perUserInstall = true
                // No cambiar nunca: permite que una versión nueva sustituya a la anterior.
                upgradeUuid = "4c6cc053-fc3a-4829-959a-966d246d7574"
            }
            linux {
                iconFile.set(project.file("icons/icon.png"))
                packageName = "agente-bolsa"
                debMaintainer = "josebamuro@users.noreply.github.com"
                menuGroup = "Office;Finance"
                appCategory = "office"
                shortcut = true
            }
        }
    }
}
