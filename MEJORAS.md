# Ideas de mejora para Pulso Lab

> **Estado (2026-12-05):** las mejoras marcadas con ✅ ya están implementadas
> (ver `CHANGELOG_MEJORAS.md`). Las demás siguen abiertas.

Ordenadas por impacto / esfuerzo. Muchas ya están apuntadas dentro de la app
(pantalla *Seguridad*), aquí van priorizadas y aterrizadas al código actual.

## 1. Confiabilidad de ejecución

**Hoy:** las órdenes programadas dependen de `WorkManager` en el teléfono → el sistema
puede retrasar horas la ejecución, matarla con Doze/batería, o no ejecutar nada si el
móvil está apagado a la hora de apertura de NY.

- **Backend de ejecución**: mover el *scheduler* a un servidor (cron + cola) que
  dispare las órdenes por REST a Alpaca. La app solo crea/edita el plan y hace polling
  del estado. Es la única forma de garantizar "09:30 NY exacto".
✅ - **Re-arme al reiniciar**: `WorkManager` pierde la orden si el usuario reinstala o si
  el proceso muere antes del `enqueue`; añadir un `BootReceiver` + un
  `reconcilePendingOrders()` que re-encole toda orden `SCHEDULED` con
  `scheduledAtMillis > now` al arrancar la app.
- **Fallback de cotización**: `executeOrderNow` usa el precio de Yahoo; si Yahoo
  devuelve 404/429 opera con `entryPriceEstimate` silenciosamente. Mejor: cancelar y
  marcar `FAILED` con motivo visible, o usar el quote del bróker como fuente primaria.
✅ - **Idempotencia**: antes de enviar, comprobar en el bróker si ya existe una orden con
  ese `client_order_id` (hoy `externalOrderId` se guarda *después* de enviar; un
  reintento del `Worker` puede duplicar la posición). Enviar un `client_order_id`
  determinista (`pulso-<orderId>`).
✅ - **Estados terminales**: `EXECUTING` puede quedarse colgado si el proceso muere →
  añadir un `reapStuckOrders()` (si `EXECUTING` > 5 min, pasa a `FAILED`).
✅ - **Zona horaria**: `computeScheduledMillis` guarda epoch, pero la UI muestra hora local
  del dispositivo y las presets dicen "Apertura NY". Mostrar siempre **ET + hora local**
  y bloquear el envío fuera de RTH (o marcar explícitamente `extended_hours=true`).

## 2. Riesgo (el corazón del producto)

✅ - **Cortacircuitos real**: implementar el drawdown diario que ya se documenta en la UI:
  bloquear nuevas órdenes si `-X%` en el día o tras `N` SL consecutivos (con tabla de
  equity diaria en Room).
✅ - **Break-even automático**: cuando el precio llega a `+SL%`, mover el SL a la entrada
  mediante `PATCH /v2/orders/{id}` del stop. Es la mejora con mejor relación
  beneficio/complejidad después del backend.
✅ - **Riesgo agregado**: `OrderViewModel` ya calcula `totalScheduledRiskPct`; usarlo para
  **rechazar** si la suma de riesgos abiertos > 6% (hoy solo se muestra).
✅ - **Correlación/sector**: etiquetar cada ticker con sector y limitar `N` posiciones por
  sector (NVDA+AMD+QQQ = un solo riesgo en la práctica).
- **Tamaño por ATR**: si `atrPct * 1.25 > stopLossPct`, reducir acciones para que el SL
  siga siendo ~1 ATR, en lugar de solo advertir (`slAtrSafe`).
- **Gap risk / earnings**: integrar un calendario de earnings (o un flag manual) y
  bloquear posiciones overnight antes de resultados.
✅ - **Comisiones y slippage**: modelar `slippage_bps` + comisión en el *paper* para que la
  esperanza mostrada sea realista (hoy asume fill perfecto al último cierre).

## 3. Datos de mercado

- **Motor de indicadores testeado**: `calculateEmaSeries` siembra con SMA y rellena el
  arranque con medias parciales; conviene contrastarlo con valores de referencia
  (TA-Lib) en tests dorados, porque un EMA mal sembrado desplaza todos los scores.
  Además, `MacdResult` con `closes.size < 26` devuelve ceros → el score queda sesgado.
✅ - **Reintentos + caché**: `scanUniverse` lanza 10 requests en paralelo sin backoff; con
  rate-limit de Yahoo fallan varias en silencio (`mapNotNull`). Añadir `retry` con
  jitter y un caché en Room de 15 min para offline.
- **Intradía**: hoy solo velas `1d`. Añadir `interval=5m` para el ticket y el
  temporizador de sesión (y así el gráfico del ticket no sale vacío con datos diarios).
- **WebSocket del bróker**: con claves configuradas, usar el stream de Alpaca para
  precio en vivo en lugar de polling a Yahoo.

## 4. Seguridad

- **Biométrico antes de operar**: `BiometricPrompt` para abrir la bóveda y para
  confirmar una orden `LIVE_API` (la pantalla Seguridad ya lo propone; falta el código).
- **`android:allowBackup="false"`** ✔ ya está, pero conviene excluir también
  `pulso_secure_vault` en `data_extraction_rules.xml` para device-transfer.
- **Rearmar la clave**: si el usuario borra el Keystore (reset/restore), `decrypt`
  devuelve `""` y la app muestra "sin configurar" sin explicar por qué → mensaje
  explícito "las claves se perdieron al restaurar el dispositivo".
- **Timeout de sesión**: limpiar credenciales descifradas de memoria y pedir de nuevo
  tras N minutos de inactividad.
- **Fijar el endpoint**: `validateBrokerUrl` acepta *cualquier* HTTPS (un MITM de DNS
  puede recibir las claves). Limitar a una allowlist (`*.alpaca.markets`) o
  certificate pinning.

## 5. IA (Agente diario)

- Hoy `PlaceholderAiRepository` es determinista (reglas). Para IA real sin exponer
  claves: **Firebase AI Logic** (Gemini) desde el cliente, o un proxy propio que firme
  la llamada en servidor (más seguro). Añadir: *streaming*, caché del briefing por día,
  y un botón "¿por qué?" que explique cada pick con los indicadores ya calculados.
- Guardarraíles: el agente nunca debe poder crear órdenes sin confirmación humana; que
  solo proponga `plan` y el usuario confirme.

## 6. Producto / UX

✅ - **Modo offline**: Room ya está; falta cachear snapshots y mostrar "última
  actualización hace X" con banner ámbar.
✅ - **Notificaciones**: aviso local cuando una orden se ejecuta/falla (hoy solo snackbar
  si la app está abierta). `WorkManager` + `NotificationChannel`.
- **Widget / tile**: "próxima orden en 12 min" y P&L del día.
✅ - **Historial de equity**: gráfico de curva de capital con los fills paper (Room ya
  guarda `executedPrice`), y métricas: win rate real, expectancy, max drawdown.
- **Accesibilidad**: los colores alcista/bajista ya se acompañan de flechas ✔; faltan
  `contentDescription` en el gráfico de velas (describir SL/TP/entrada) y soporte de
  fuente grande en las filas de KPI.
- **i18n**: hay mucho texto hardcodeado en español dentro de los composables; moverlo a
  `strings.xml` permitiría EN/ES.
- **Onboarding**: un "modo demo" con datos semilla para que la primera pantalla no quede
  vacía si Yahoo falla o no hay red.

## 7. Ingeniería / CI

✅ - **GitHub Actions**: no hay workflow. Añadir uno con `./gradlew :app:assembleDebug
  testDebugUnitTest lintDebug` en cada PR (así este fallo se habría visto al instante).
- **`gradle/wrapper/gradle-wrapper.jar`** está en el repo (correcto), pero conviene
  `gradle wrapper --gradle-version 9.3.1 --validate-distribution` para re-sellar el
  checksum; `distributionSha256Sum` está vacío en `gradle-wrapper.properties`.
- **Instrumented tests**: `ExampleInstrumentedTest` no cubre nada del dominio; mover los
  tests de riesgo (que son los valiosos) también a Robolectric para correrlos sin
  emulador en CI.
- **Versionado**: `versionCode = 1` fijo; automatizar con `git rev-list --count HEAD`.
- **Dependencias**: subir `lifecycle 2.8.7` (ya hay 2.10.x), `navigation 2.8.9`,
  `activity-compose 1.10.1`; y evaluar KSP `2.3.15` + Kotlin 2.4.x alineados.
- **R8 en release**: activar `isMinifyEnabled = true` + `isShrinkResources = true`
  (las reglas ya están preparadas) para bajar ~30-40% el tamaño de la APK.
