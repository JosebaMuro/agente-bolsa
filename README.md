# Agente Bolsa

App Android con un agente de inversión con IA que opera acciones de EE. UU. con prudencia.
Usa **Alpaca** como broker (con cuenta simulada gratuita) y **Claude** (Anthropic) o **cualquier API compatible con OpenAI** (OpenAI, OpenRouter, Groq, DeepSeek, Mistral, Ollama, LM Studio…) para analizar el mercado.

> Invertir conlleva riesgo de pérdida. Esta app no es asesoramiento financiero y ningún agente garantiza beneficios.
> Empieza siempre en modo simulado.

## Qué hace

- **Cartera**: valor total, resultado del día, efectivo, posiciones con minigráfico y botón de parada de emergencia.
- **Agente**: analiza tu lista de acciones (tendencia, medias móviles, RSI, volatilidad y noticias recientes) y propone compras y ventas explicadas en español.
- **Gestor de riesgo** (siempre por encima de la IA):
  - máximo 10 % de la cartera por acción,
  - stop-loss del 5 % y recogida de beneficios del 15 % en cada compra (órdenes *bracket* en el broker),
  - venta de protección si una posición cae por debajo del stop-loss,
  - freno diario: si la cartera pierde un 2 % en el día, no se compra nada más,
  - 20 % mínimo siempre en efectivo, máximo 8 posiciones y 3 órdenes por análisis,
  - confianza mínima de la IA del 65 %.
  Todo se puede ajustar.
- **Modo simulado / real**: el modo real exige escribir «REAL» para activarlo y confirmar cada orden.
- **Agente automático**: analiza en segundo plano cada 30 min a 4 h mientras la bolsa está abierta y te avisa con notificaciones.
- **Preguntar**: chat para preguntarle al agente por tu cartera o el mercado.

## Puesta en marcha

1. Instala el APK de la última versión en [Releases](../../releases) (permite «instalar apps de origen desconocido»).
2. Crea una cuenta gratuita en [alpaca.markets](https://alpaca.markets) y genera las claves de **Paper Trading**.
3. Crea una clave de API en [console.anthropic.com](https://console.anthropic.com), o usa tu proveedor compatible con OpenAI (en Ajustes › Inteligencia artificial pones la URL, el modelo y la clave).
4. En la app, ve a **Ajustes**, pega las claves, pulsa **Guardar** y luego **Probar conexión**.
5. En **Agente**, pulsa **Analizar ahora**.

Las claves se guardan cifradas (Android Keystore) solo en el móvil; no están en el código ni en copias de seguridad.

## Coste aproximado

Alpaca es gratis. Cada análisis con Claude cuesta céntimos (más si activas las noticias o usas Opus).
Con el agente automático cada hora son unos 7 análisis al día de mercado; puedes elegir un modelo más barato en Ajustes.

## Estructura

- `core/`: lógica en Kotlin puro (broker Alpaca, analista Claude, gestor de riesgo, agente) con pruebas.
- `app/`: app Android (Jetpack Compose).

Para probar solo la lógica sin Android SDK: `./gradlew -PcoreOnly=true :core:test`.
Para publicar una versión nueva, sube el número del archivo `VERSION`: GitHub Actions compila el APK y crea el release `vX.Y.Z`.
