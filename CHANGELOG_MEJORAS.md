# Mejoras implementadas (2026-12-05)

Rama `arena/b916a382-pulso`. Todo lo de abajo compila con `:app:assembleDebug` /
`:app:assembleRelease` y tiene tests unitarios nuevos en `app/src/test`.

## 1. Riesgo de cartera real (antes solo se mostraba)

- **Cortacircuitos diario**: si el P&L del día toca `-X%` del capital, o si hay `N`
  Stop-Loss consecutivos, **se bloquean nuevas entradas** (`AggregateRiskEvaluator`).
- **Riesgo agregado**: suma de riesgos 2% de órdenes programadas + abiertas; si supera el
  máximo (default 6%) no se encola la nueva orden.
- **Correlación por sector**: `SectorCatalog` clasifica semis/tech/consumo/ETF/cripto y
  limita posiciones simultáneas por sector (NVDA + AMD + QQQ ya no cuentan como 3 riesgos).
- Todo configurable y persistido en DataStore: `RiskGuardrails` (cortacircuitos, SL
  consecutivos, riesgo agregado, sector, slippage, comisión) con recorte a rangos seguros.
- UI: nueva tarjeta **"Reglas de Cartera"** en la pestaña Seguridad.

## 2. Ciclo de vida de las posiciones (antes quedaban "ejecutadas" para siempre)

- Nuevo estado `CLOSED` y journal `trade_journal` (Room v2 con migración 1→2).
- `PositionMonitorWorker` (cada 15 min) cierra la posición al tocar **SL/TP**, aplica
  **break-even** al 50% del TP y registra el P&L real.
- `reapStuckOrders()`: órdenes atascadas en `EXECUTING` > 5 min pasan a `FAILED`.
- `rearmPendingOrders()` + `BootReceiver` (BOOT_COMPLETED / MY_PACKAGE_REPLACED):
  se re-encolan las órdenes programadas que quedaron sin WorkManager.
- Acciones de UI: **Cerrar** posición abierta y "Revisar SL/TP ahora".

## 3. Ejecución más honesta

- **Sin precio de mercado no se opera**: antes se hacía fill con `entryPriceEstimate`
  (fills falsos). Ahora falla con motivo visible.
- **Slippage + comisión** en el paper (`ExecutionCostModel`): comprar llena más caro,
  vender más barato; el P&L del journal es neto.
- **Idempotencia**: `client_order_id = "pulso-<id>"` en Alpaca y `enqueueUniqueWork` con
  `REPLACE`, así un reintento no duplica la posición.
- **Reintentos** del Worker solo para errores transitorios (IOException, 5xx, timeouts).
- **Bloqueo de horario** opcional: si está fuera de RTH la orden falla explicando por qué.

## 4. Datos y offline

- Caché en Room de las últimas cotizaciones (`market_cache`, 15 min de frescura) con
  banner ámbar "mostrando caché de hace X min".
- `fetchWithRetry` con backoff exponencial (Yahoo rate-limita y antes fallaban en
  silencio por `mapNotNull`).
- Contador de sesión NY en el banner del escáner ("Cierra NY en 2h 15m" / "Abre en 18h").

## 5. Analítica real + IA auditable

- `PerformanceAnalytics`: win rate, esperanza, profit factor, max drawdown, rachas y
  **curva de equity** calculados sobre operaciones cerradas, no sobre supuestos.
  Tarjeta "Desempeño Real" con gráfico (`EquityCurveChart`).
- Cada pick del agente incluye **"¿Por qué?"** con RSI/EMA/MACD/ATR/volumen y riesgo por
  acción, para poder auditarlo contra los indicadores reales.

## 6. Operación

- Notificaciones locales de ejecución/cierre (`NotificationChannel`, permiso
  POST_NOTIFICATIONS solicitado en runtime).
- CI de GitHub Actions (`android-ci.yml`): assembleDebug + testDebugUnitTest + lint en
  cada push/PR. Este fallo de compilación se habría visto en el PR.

## Tests nuevos

- `RiskGuardsUnitTest`: cortacircuitos, límite diario, riesgo agregado, correlación,
  métricas de desempeño, slippage, guardarraíles recortados y calendario de sesión.
- `OrderRiskGateTest`: la orden **no se persiste** cuando el cortacircuitos o el riesgo
  agregado la bloquean; y sí se persiste cuando todo pasa.

## Pendiente (requiere backend / claves)

- Scheduler en servidor para garantizar 09:30 ET exacto (WorkManager puede retrasarse por
  Doze). La app ya está preparada: re-arme, idempotencia y estados terminales.
- Gemini real vía Firebase AI Logic o proxy propio.
- `BiometricPrompt` antes de confirmar órdenes LIVE y pinning/allowlist del endpoint.
