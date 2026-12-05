# Por qué no compilaba la APK (y qué se corrigió)

Fecha: 2026-12-05 · Rama: `arena/b916a382-pulso`

## Causa raíz

El código de UI usaba API de **Material3 1.4** (`MenuAnchorType`, `menuAnchor(type)`,
`ExposedDropdownMenu`), pero el BOM de Compose fijado era **`2024.09.00`**, que
resuelve a **material3 1.2.1**. Ahí `MenuAnchorType` no existe → `compileDebugKotlin`
falla con *"Unresolved reference: MenuAnchorType"*. Es el primer error de compilación
real del módulo.

Adicionalmente había dos problemas que rompen la compilación por sí solos:

1. `PulsoViewModel.kt` estaba **truncado**: la clase no cerraba (faltaba la llave final
   tras `clearVault()`), así que todo el módulo fallaba al compilar.
2. `MainActivity.kt` usaba `@Preview` sin el `import androidx.compose.ui.tooling.preview.Preview`.

Y un fallo que solo aparece en la APK, no en el compilador:

3. `MarketDataRepository` y `PaperBrokerClient` usan `KotlinJsonAdapterFactory`
   (`com.squareup.moshi:moshi-kotlin`). Estaba solo como `ksp`, es decir, **no se
   empaquetaba en la APK** → `ClassNotFoundException` en tiempo de ejecución al pedir
   cotizaciones. En Compose/Retrofit es el fallo clásico de "funciona en Debug/Studio
   pero la APK no carga datos".

## Cambios aplicados

| Archivo | Cambio |
|---|---|
| `gradle/libs.versions.toml` | Compose BOM `2024.09.00` → **`2025.12.01`** (Compose UI 1.10, material3 **1.4.0**, que ya trae `MenuAnchorType`) |
| `app/build.gradle.kts` | `compileOptions` / toolchain a **Java 17** (Compose 1.10 y M3 1.4 se publican en bytecode 17); se mantiene `compileSdk 36.1` (lo exige `androidx.core 1.18.0`) |
| `app/build.gradle.kts` | `implementation(libs.moshi.kotlin.codegen)` para que `KotlinJsonAdapterFactory` y `kotlin-reflect` lleguen al APK |
| `app/proguard-rules.pro` | `-keep` de DTOs Moshi/Retrofit y de las clases generadas de Room (la release compila con R8) |
| `OrdersScreen.kt` | `menuAnchor(MenuAnchorType.PrimaryEditable, enabled = true)` → `menuAnchor(MenuAnchorType.PrimaryEditable)` (esa sobrecarga no existe en 1.4.0) |
| `PulsoViewModel.kt` | Se cierra la clase y se añaden `clearBrokerTestState()` / `refreshAiBriefing()` |
| `OrderViewModel.kt` | Se añade `revalidatePlan(symbol, plan)` (revalidación con la config activa) |
| `MainActivity.kt` / `RiskAndSecurityScreen.kt` | `@Preview` con import y `PulsoLabTheme` importado |
| `ApiVaultScreen.kt` | **Bug funcional**: se limpiaban `apiKeyId`/`apiSecret` antes de que la corrutina del ViewModel los persistiera → se guardaban vacíos y la bóveda quedaba "sin configurar". Ahora se capturan en locales primero |

## Segunda ronda: lo que solo se ve en un clon limpio / CI

Sin JDK ni SDK en el entorno de trabajo no se podía ejecutar Gradle, así que se añadió
`.github/workflows/android-ci.yml`. Al ejecutarlo se destaparon **cuatro fallos más** que
en local quedaban ocultos (firmas y JDK ya presentes en la máquina):

| # | Síntoma | Causa | Fix |
|---|---|---|---|
| 1 | `Plugin [id: org.gradle.toolchains.foojay-resolver-convention, version: 1.0.0] was not found` | El plugin no resuelve fuera del Gradle Plugin Portal | Se elimina de `settings.gradle.kts`; el JDK 17 lo aportan `setup-java` / AI Studio |
| 2 | `Keystore file .../debug.keystore not found` (`:app:validateSigningDebug`) | `debug.keystore` está en `.gitignore` | `storeFile` con valor nulo ya no rompe; ver #2b |
| 2b | `SigningConfig "debugConfig" is missing required property "storeFile"` (`:app:packageDebug`) | Asignar `storeFile = null` deja la config inválida | El `buildType` debug usa el signing config **debug nativo** de Gradle si el archivo no existe |
| 3 | `Unable to strip the following libraries ...` (`:app:packageDebug`) | AGP 9 sin NDK/`llvm-strip` trata el aviso como error | `packaging { jniLibs { keepDebugSymbols += "**/*.so" } }` |
| 4 | `Unresolved reference 'evaluateAccountRisk'`, `Check for instance is always 'false'`, `Unresolved reference 'capitalRiskPct'`, `Suspend function ... can only be called from a coroutine` | Bugs de la primera pasada de mejoras | Implementado el gate, comparación por `name`, `plan.accountImpactLossPct`, `refreshAiBriefing()` dentro de `viewModelScope.launch` |

Resultado en `main` (`d4009ca`): `assembleDebug` ✅ (APK 24,8 MB), `testDebugUnitTest` ✅
(21 tests), `lintDebug` ✅.

## Cómo verificar

```bash
./gradlew :app:assembleDebug        # APK de depuración
./gradlew :app:assembleRelease      # APK firmada (R8)
./gradlew :app:testDebugUnitTest    # TradingEngineUnitTest + OrderViewModelTest
```

Si el error vuelve a ser `Unresolved reference: MenuAnchorType`, es que alguien
bajó el BOM por debajo de `2025.09.00` (primer BOM con material3 1.4.0).

## Notas de versiones

- `compose-bom 2025.12.01` → material3 1.4.0 (estable), ui/foundation/runtime 1.10.0.
- `androidx.core 1.18.0` exige `compileSdk 36.1`; `1.19.x` exige 37 (no usar todavía).
- KSP `2.3.14` se mantiene: es el que el proyecto ya usa con Kotlin 2.4.21. Si Gradle
  queja de desalineación KSP/Kotlin, subir a `2.3.15`.
- BOM 2025.12 es además el último con material3 **1.4**; el BOM 2026.x ya trae
  material3 1.5, que **renombra** `MenuAnchorType` → `ExposedDropdownMenuAnchorType`.
  Si se sube el BOM, hay que actualizar ese import/uso.
