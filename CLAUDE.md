# Mi Radio

App de radio (FM/AM de catálogo + online) para el papá de Adrian. Se usa en un TCL que hace de pantalla del auto, sobre todo acostado y de reojo.

- Stack: Kotlin 2.1 + Jetpack Compose + Media3 1.5 (ExoPlayer + MediaSessionService), AGP 8.7, Gradle 8.14, JDK 17. Paquete `uy.adrian.miradio`.
- Plan, contexto y decisiones: vault de Obsidian `F:\Vault\Idea\Proyectos\Mi Radio\` (Plan, Contexto, Decisiones, Log). Producto y tono: `PRODUCT.md`.
- Publicación: cada push a `main` compila en GitHub Actions y publica `MiRadio.apk` en Releases (versión `0.1.<corrida>`), firmado con la clave fija (`F:\AndroidCreation\firmas`, nunca en el repo).

## Compilar en la PC
```
export JAVA_HOME="C:/Program Files/Java/jdk-17.0.4"
./gradlew.bat assembleDebug -q --console=plain
```
(`local.properties` con `sdk.dir` ya existe y está en .gitignore.)

## Reglas
- Hablarle a Adrian en español. Textos de la app en español, sin emojis.
- Contar el plan antes de cambiar; si algo es ambiguo, preguntar.
- Ninguna tecla nueva en la pantalla principal: lo nuevo va en Ajustes o en pantallas existentes.
- Pensar en pantalla de auto: cosas grandes, de reojo, acostado y parado.

## Cómo se trabaja
Opus planifica, decide y revisa (git diff, compila); el código concreto lo escriben subagentes (Sonnet lo fácil, Opus lo difícil; nunca Fable) con tareas que se alcanzan solas. Cada tanda del Plan termina en una versión probada en el X3 por ADB, con notas del vault al día.
