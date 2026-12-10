Agente de inversión con IA para Android, Windows y Linux (Alpaca + Claude o cualquier IA compatible con OpenAI).

**Novedad en 1.2.0**: versión de escritorio para Windows y Linux, con las mismas pantallas que la del móvil.

**Qué archivo descargar** (abajo, en *Assets*)
- Android: `AgenteBolsa-X.Y.Z.apk`. Ábrelo en el móvil; Android te pedirá permitir instalar apps de este origen.
- Windows: `…-windows-x64.msi` (instalador; no pide permisos de administrador) o `…-windows-x64-portable.zip` (descomprime y abre `AgenteBolsa.exe`; ajustes y claves se guardan en la carpeta `datos`).
- Linux: `…-linux-amd64.deb` (Debian, Ubuntu, Mint), `…-linux-x86_64.AppImage` (cualquier distribución: dale permiso de ejecución y ábrelo) o `…-linux-x64.run` (instalador para tu usuario: `sh AgenteBolsa-X.Y.Z-linux-x64.run`).
- Windows y SmartScreen: como el instalador no está firmado con un certificado de pago, Windows puede avisar; pulsa «Más información» › «Ejecutar de todas formas».

**Cómo empezar**
1. Instala la versión de tu dispositivo.
2. Crea una cuenta gratuita en alpaca.markets y genera las claves de **Paper Trading** (dinero ficticio).
3. Crea una clave de API en console.anthropic.com, o usa tu proveedor compatible con OpenAI.
4. En la app: **Ajustes** → pega las claves → **Guardar** → **Probar conexión**. Después, en **Agente**, pulsa **Analizar ahora**.

**Incluye**
- Cartera con resultado del día, efectivo, posiciones con minigráfico y parada de emergencia.
- Análisis con Claude (tendencia, medias, RSI, volatilidad y noticias recientes), explicado en español.
- Gestor de riesgo que manda sobre la IA: 10 % máximo por acción, stop-loss 5 %, recogida de beneficios 15 %, freno si se pierde un 2 % en el día, 20 % mínimo en efectivo. Todo ajustable.
- Modo simulado por defecto; el modo real exige escribir «REAL» y confirmar cada orden.
- Agente automático en segundo plano con notificaciones, y chat para hacerle preguntas.

Las claves se guardan cifradas solo en tu dispositivo (en el ordenador, en el almacén de claves del sistema). Invertir conlleva riesgo; esto no es asesoramiento financiero.
