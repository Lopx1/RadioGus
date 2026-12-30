# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

Gus, el padre de Adrian. La usa sobre todo **en el auto**: el teléfono (Samsung) va en un soporte, acostado, y lo mira de reojo mientras maneja. El sonido sale por Bluetooth (auto o auriculares). Escucha sobre todo FM con música, pero también un poco de todo (AM, radios online, otros países). Le gusta ecualizar.

Adrian es quien la construye y la mantiene; no es el usuario final.

## Product Purpose

Una radio de teléfono que se sienta como una radio de verdad: elegir una emisora girando un dial y volver a las de siempre con un toque, sin pelearse con menús. Éxito = que Gus la prenda en el auto, toque una favorita y no tenga que mirar más la pantalla.

## Positioning

Hecha a medida para una persona: la estética del dial anticuado que a Gus le gustó (FM Radio‑7), todas las radios uruguayas en el dial con su frecuencia real, y favoritas con el número bien grande. No tiene publicidad ni cuentas.

## Operating Context

- Uso principal: teléfono acostado en soporte del auto, mirada de reojo, toques rápidos con un dedo. El modo horizontal es el que más se usa.
- También: vertical en la mano, de cerca.
- Audio por Bluetooth; datos móviles cuando está en la calle (por eso importa el ahorro de datos).
- Las radios se cambian con el dial, con ‹ ›, con las favoritas y (pendiente) con los botones del auto/volante.

## Capabilities and Constraints

- Kotlin + Jetpack Compose + Media3 (MediaSessionService), `android.media.audiofx` para ecualizar.
- Radios: catálogo propio de Uruguay (`app/src/main/assets/catalogo_uruguay.json`) + Radio Browser. Bandas FM, AM y ONLINE; otros países desde Emisoras.
- La radio FM por antena no es posible desde una app propia; solo se abre la de fábrica si existe.
- Pantalla principal hecha de bloques (Visor, Dial, Volumen, Sintonía, Memorias) que el usuario mueve y estira en modo edición, con diseño separado para horizontal y vertical.
- Se compila e instala desde GitHub Actions (repo `Lopx1/RadioGus`).
- Decisión abierta: soporte de Android Auto (Media3 lo permite con un MediaLibraryService).
- Decisión abierta: que los botones siguiente/anterior del auto o los auriculares pasen de favorita.

## Brand Commitments

- Nombre visible: "Radio Gus".
- Estética que Gus eligió de referencia: FM Radio‑7 (fondo gris oscuro, dígitos de 7 segmentos, aguja roja, botones grises en bloque). Es vinculante.
- Español rioplatense, de vos, frases cortas.

## Evidence on Hand

- Capturas de referencia que le gustaron a Gus (FM Radio‑7, FM Radio, Basic Tuner) y capturas reales de la app en el teléfono, compartidas por Adrian en el chat el 2026-11-29.
- No hay testimonios, métricas ni usuarios más allá de Gus; no inventarlos.

## Product Principles

1. **De reojo primero.** Todo lo importante se tiene que entender en un segundo con el teléfono en el soporte del auto.
2. **El número manda.** La frecuencia es lo más grande; el nombre de la radio es secundario.
3. **Un toque, no un menú.** Las acciones de uso diario (favorita, siguiente, pausa) están siempre a la vista y son grandes.
4. **Que parezca una radio.** El dial, los segmentos y la aguja son parte del producto, no adorno.
5. **Él decide cómo se ve.** Tamaños y lugares se pueden ajustar; los cambios nunca rompen lo que ya funciona.

## Accessibility & Inclusion

- Vista: ve bien si los números son grandes; no hace falta todo gigante, pero la frecuencia y las favoritas sí.
- Uso manejando: áreas de toque grandes (mínimo 48dp, ideal más), alto contraste, sin gestos finos obligatorios para lo diario.
- Respetar la letra grande del sistema sin que se desborde lo que ya está calculado por tamaño de caja.
