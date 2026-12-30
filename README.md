# RadioGus (Mi Radio)

App de radio para Android hecha para mi papá: se maneja de reojo en la pantalla del auto, en el celu y en la tele con el control remoto. Dial anticuado, radios de Uruguay y de otros países, canales de YouTube en vivo y salvapantallas que se mueve con la música.

## Instalar
Bajá `MiRadio.apk` de la última versión en [Releases](../../releases) e instalalo en el teléfono o la tele (Android 8 o más nuevo). Cada versión instala encima de la anterior. También se puede seguir con [Obtainium](https://github.com/ImranR98/Obtainium) para recibir las actualizaciones solas.

## Qué hace
**Radio**
- Modo **Dial** (regla con aguja roja que se arrastra) o modo **Perilla** (ventana FM/AM de radio de mesa con perilla de sintonía), y perilla de volumen.
- Bandas FM, AM y EN VIVO. Uruguay sale de un catálogo propio (`app/src/main/assets/catalogo_uruguay.json`) más [Radio Browser](https://www.radio-browser.info); otros países desde Emisoras.
- 6 memorias (mantener apretada una para guardar), favoritas, historial y búsqueda tolerante a errores.
- Canales de YouTube en vivo como radios (se agregan compartiendo el enlace o pegándolo en Emisoras). Deslizando el dial se ve el video del vivo, hasta 480p y con tope de ~1,3 Mbps.
- Ecualizador del sistema con presets propios y refuerzo de graves; volumen parejo entre radios.
- Calidad Automática / Ahorro / Normal / Alta, MB del mes con aviso y, en el visor, lo que la app está bajando de verdad (se actualiza cada 5 s).
- Sigue sonando con la pantalla apagada, widget de pantalla de inicio y botones de auriculares Bluetooth.

**Pantalla**
- Modo edición: cada bloque se mueve y se agranda, con deshacer, imán y diseños listos.
- Pantalla grande y salvapantallas (sin, quieto o en movimiento): Radio clásica con barras, Túnel ([projectM](https://github.com/projectM-visualizer/projectm)), Ondas, Círculo, Reloj grande y Noche, con hora, clima ([Open-Meteo](https://open-meteo.com)) y velocidad en el auto. Los logos de las radios se guardan en un caché chico (5 MB).

**Tele (Android TV / Chromecast)**
- Todo se maneja con el control: las flechas mueven el foco; **OK agarra** una perilla o el dial (‹ › giran) y **OK otra vez o Atrás** la suelta; **OK mantenido** pone pausa.
- En el dial de un canal de YouTube, la flecha hacia el lado del video lo abre.

**Compartir**
- Radios, memorias y ajustes se pueden pasar a otro teléfono en un archivo `.radiogus`, por ejemplo por WhatsApp.

## Compilar
Requisitos: JDK 17 y el SDK de Android (el NDK 27.2.12479018 y CMake 3.31.5 se bajan solos; hacen falta para el Túnel).
```
./gradlew assembleDebug        # APK de prueba
./gradlew testDebugUnitTest    # tests
```
Cada push a `main` compila en GitHub Actions y publica `MiRadio.apk` en Releases como `0.1.<corrida + 955000>`, firmado con la clave fija (guardada como secreto, nunca en el repo).

## Catálogo propio
`catalogo_uruguay.json` es la lista de radios de Uruguay con frecuencia y ciudad. Si se pone su URL raw en `Config.CATALOGO_URL`, la app la baja sola cada 3 días.

## Créditos y licencias
- Fuente de 7 segmentos: DSEG (OFL, `app/src/main/assets/DSEG-LICENSE.txt`).
- Túnel: projectM 4.1.8 (LGPL 2.1, código en `app/src/main/cpp/projectm`) y presets de MilkDrop (autores en `app/src/main/assets/tunel/CREDITOS.txt`).
- Radios online y logos: radio-browser.info. Clima: Open-Meteo. YouTube: NewPipe Extractor.
