---
target: toda la app
total_score: 25
max_score: 40
na_heuristics: 
p0_count: 0
p1_count: 4
target_identity: "file:/home/claude/MiRadio/app/src/main/java/uy/adrian/miradio/ui"
timestamp: 2026-11-30T00-07-37Z
slug: app-src-main-java-uy-adrian-miradio-ui
closed: true
---
# Crítica Mi Radio v0.1.6 — 25/40

Heurísticas: 1:2 estado (falla se ve como pausa) · 2:3 (Nº en WEB) · 3:2 (Reiniciar sin confirmar, Back no sale de edición) · 4:2 (WEB/ONLINE, dos pares de flechas) · 5:2 (Apagar/Editar/Reiniciar juntos) · 6:3 · 7:3 (falta volante) · 8:3 · 9:2 (sin reintentar en principal) · 10:3.

Especificidad: principal propia (FM Radio-7); secundarias genéricas Material. Detector web: 0 hallazgos (no aplica a Kotlin).

## Priority Issues
1. [P1] Reiniciar sin confirmación en el lugar de Ajustes (PantallaRadio acciones) — harden
2. [P1] Falla de conexión se muestra como "En pausa" (EstadoAudio sin error) — harden
3. [P1] Toques < 48dp: botones transporte ~42-45dp, riel 7 ítems con etiquetas cortadas, BotonMini 30dp, esquinas 34dp, Volver 44dp, pestañas/chips ~36-40dp — distill/adapt
4. [P1] Contraste: sin señal 1,4:1 (Dial puntos, Emisoras etiqueta); aguja GRIS 2,88; borde elegido VERDE 2,68; textoSuave sobre botón 3,3-4,25 — polish
5. [P2] Secundarias con Material genérico; preajustes/temporizador sin estado elegido; país en inglés — polish/clarify
6. [P3] Estado y "sonando" chicos en el visor — typeset

## Persona red flags
Gus manejando: flechas parecidas, riel de 7, fallas como pausa. Casey: Back cierra la app en edición. Sam: Canvas sin semántica, mini botones 30dp.

## Minor
"—" sin radio; memorias WEB sin número; faders dentro de verticalScroll; "dB arriba · Hz abajo".
