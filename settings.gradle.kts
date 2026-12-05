pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}

// OJO: no se declara el plugin foojay-resolver-convention. No se resuelve en entornos
// limpios (CI, sandboxes sin acceso al Gradle Plugin Portal) y el proyecto no lo necesita:
// AI Studio y actions/setup-java ya proveen el JDK 17 que pide jvmToolchain(17).

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
  }
}

rootProject.name = "Pulso Lab"

include(":app")
