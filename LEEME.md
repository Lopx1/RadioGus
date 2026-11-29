# Mi Radio

App de radio para papá: dial anticuado, radios de Uruguay y de otros países, favoritas, ecualizador y ahorro de datos.

## Cómo probarla
1. Descomprimí la carpeta en `F:\AndroidCreation\MiRadio`.
2. Abrila con Android Studio (File → Open). La primera vez baja Gradle y las librerías.
3. Con el teléfono conectado por USB: `gradlew installDebug`.

Para pasársela a tu padre sin cable: `gradlew assembleRelease` y mandale `app\build\outputs\apk\release\app-release.apk`.

## Qué hace
- Dial con aguja roja que se arrastra; al soltar engancha la radio más cercana.
- Bandas FM / AM / ONLINE. Uruguay sale de un catálogo propio (`app/src/main/assets/catalogo_uruguay.json`) + Radio Browser.
- Otros países: Emisoras → País → Cambiar.
- ★ guarda favoritas; las 6 primeras son las "memorias". ⏮ ⏭ saltan entre favoritas, ‹ › entre radios, – + volumen.
- Ecualizador del propio Android (las bandas que tenga el teléfono) + refuerzo de graves.
- Calidad: Automática / Ahorro / Normal / Alta. Con pausa de más de 30 s corta la conexión.
- Sigue sonando con la pantalla apagada y responde a los botones de los auriculares Bluetooth.
- Temporizador para apagarse sola.
- Botón para abrir la radio FM de fábrica del teléfono (si la trae).

## Nuestra "API"
`catalogo_uruguay.json` es la lista propia. Si la subís a un repo público de GitHub y ponés la URL raw en `Config.CATALOGO_URL`, la app la baja sola cada 3 días.
Las que tienen `"revisar": true` tienen la frecuencia dudosa.

## Créditos
Fuente de 7 segmentos: DSEG (licencia OFL, ver `assets/DSEG-LICENSE.txt`). Radios online: radio-browser.info.
