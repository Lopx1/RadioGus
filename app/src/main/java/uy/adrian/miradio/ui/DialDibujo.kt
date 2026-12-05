package uy.adrian.miradio.ui

import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import uy.adrian.miradio.data.Banda
import uy.adrian.miradio.data.Emisora

/*
 * Dibujo del modo "Dial" (la regla): la escala de sintonía de una radio de mesa.
 *
 * Capas, de atrás para adelante:
 *  1. Frente de la radio del color del tema (el mismo marco que la ventana del modo Perilla),
 *     con un cepillado horizontal muy suave.
 *  2. Dos teclas oscuras con aro de metal en las franjas de los costados; la flecha ‹ › la pinta
 *     FlechaSalto encima, y acá se le dibuja la ranura (sombra arriba, filo de luz abajo) para que
 *     parezca grabada.
 *  3. Ventana hundida: rebaje (oscuro arriba, claro abajo), vidrio del color del visor, luz de fondo
 *     del color de los números que se apaga hacia los costados, sombra interior arriba.
 *  4. Escala impresa: dos líneas base con rayitas enfrentadas en tres niveles (con número, intermedia,
 *     menor), números grandes alternando arriba y abajo, y en el carril del medio los puntitos de las
 *     radios (con halito solo la que queda bajo la aguja).
 *  5. Aguja roja con sombra, halo y un filo de luz (lo único que cambia al arrastrar).
 *  6. Reflejos del vidrio encima de todo.
 *
 * Todo lo fijo se arma una sola vez (drawWithCache); se rearma solo si cambia el tamaño, la banda,
 * la lista, el tema de colores o la letra. En cada cuadro solo se lee [valor].
 */
internal fun CacheDrawScope.dibujoRegla(
    medidor: TextMeasurer,
    banda: Banda,
    emisoras: List<Emisora>,
    apagadas: Set<String>,
    escalaNumeros: Float,
    margen: Float,
    /** Acá se anota dónde quedó la escala (x inicial y final), para que el dedo coincida. */
    limites: FloatArray,
    valor: () -> Float,
): DrawResult {
    val w = size.width
    val h = size.height
    val rango = rangoDial(banda, emisoras.size)
    val lista = esDeLista(banda)

    // Colores del tema: al leerlos acá, si cambia el tema se rearma el dibujo
    val visor = Retro.visor
    val digito = Retro.digito
    val linea = Retro.linea
    val aguja = Retro.aguja
    val escala = Retro.escala
    val sinSenal = Retro.sinSenal

    // ---------------------------------------------------------------- Medidas
    val radioFrente = 5.dp.toPx()
    val borde = (minOf(w, h) * 0.06f).coerceIn(3.dp.toPx(), 8.dp.toPx())
    val lado = maxOf(margen, borde)
    val gx0 = lado
    val gx1 = maxOf(w - lado, gx0 + 1f)
    val gy0 = borde
    val gy1 = maxOf(h - borde, gy0 + 1f)
    val gw = gx1 - gx0
    val gh = gy1 - gy0
    val radioVidrio = (gh * 0.06f).coerceIn(3.dp.toPx(), 7.dp.toPx())
    val padV = (gh * 0.06f).coerceIn(2.dp.toPx(), 8.dp.toPx())
    val padH = 6.dp.toPx()
    val ah = gh - 2 * padV
    val filasNumeros = if (lista) 1 else 2
    val carril = (ah * 0.08f).coerceIn(6.dp.toPx(), 12.dp.toPx())

    // Letra: que llene el alto del vidrio. Se prefieren MÁS números aunque queden chicos (el tamaño se
    // ajusta a mano en el modo edición): siempre FM cada 1 MHz (AM cada 100 kHz) achicando la letra hasta
    // un mínimo legible; solo si ni a ese mínimo entran sin pisarse se pasa a cada 2 y, si tampoco, a cada 4.
    // La escala del usuario cuenta: si con ella los números se pisarían, se numera menos seguido.
    val anchoUtil = gw - 2 * padH
    fun porAncho(k: Float) = anchoUtil * k / (2f + 1.75f * k)
    val tope = 44.dp.toPx()
    val objetivo = minOf(ah * (if (lista) 0.36f else 0.22f), tope)
    val opciones: List<Int> = when (banda) {
        Banda.FM -> listOf(1, 2, 4)
        Banda.AM -> listOf(100, 200, 400)
        Banda.WEB, Banda.YT -> listOf(0)
    }
    fun kDe(p: Int): Float = when (banda) {
        Banda.FM -> 2f * p / 20.5f
        Banda.AM -> 2f * p / 1180f
        Banda.WEB, Banda.YT -> {
            val total = emisoras.size.coerceAtLeast(1)
            val cada = if (total <= 30) 1 else if (total <= 150) 5 else 10
            (5f * cada / maxOf(1, total - 1)).coerceAtMost(0.5f)
        }
    }
    val letraMinima = 10.dp.toPx()
    val paso = opciones.firstOrNull {
        val ajuste = porAncho(kDe(it))
        ajuste >= letraMinima && minOf(ajuste, objetivo) * escalaNumeros <= ajuste
    } ?: opciones.last()
    val maxAlto = maxOf(8.dp.toPx(), ah * (if (lista) 0.46f else 0.28f))
    val letra = (minOf(porAncho(kDe(paso)), objetivo) * escalaNumeros).coerceIn(8.dp.toPx(), maxAlto)
    val estilo = TextStyle(
        color = digito,
        fontSize = letra.toSp(),
        fontWeight = FontWeight.Bold,
        shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1.dp.toPx()), 2.dp.toPx()),
    )
    val altoNumero = medidor.measure("88", estilo).size.height.toFloat()
    val masAncho = when (banda) {
        Banda.FM -> "108"
        Banda.AM -> "170"
        Banda.WEB, Banda.YT -> emisoras.size.coerceAtLeast(1).toString()
    }
    val mitad = medidor.measure(masAncho, estilo).size.width / 2f

    // La escala queda adentro del vidrio, con lugar para medio número en cada punta
    val x0 = gx0 + padH + mitad
    val x1 = maxOf(gx1 - padH - mitad, x0 + 1f)
    limites[0] = x0
    limites[1] = x1
    val span = (rango.endInclusive - rango.start).let { if (it <= 0f) 1f else it }
    fun x(v: Float) = x0 + ((v - rango.start) / span).coerceIn(0f, 1f) * (x1 - x0)

    // Rayitas tan altas como deje el lugar: números + rayitas + carril llenan el vidrio
    val hueco = (letra * 0.12f).coerceIn(2.dp.toPx(), 6.dp.toPx())
    val largo = ((ah - filasNumeros * (altoNumero + hueco) - carril) / 2f).coerceIn(3.dp.toPx(), 40.dp.toPx())
    val bloque = filasNumeros * (altoNumero + hueco) + 2 * largo + carril
    val arriba = (gy0 + padV + (ah - bloque) / 2f).coerceAtLeast(gy0 + 1.dp.toPx())
    val yNumArriba = arriba
    val yBaseArriba = arriba + altoNumero + hueco
    val yCarril = yBaseArriba + largo + carril / 2f
    val yBaseAbajo = yBaseArriba + 2 * largo + carril
    val yNumAbajo = yBaseAbajo + hueco

    // ---------------------------------------------------------------- Escala (posiciones fijas)
    // Tres niveles de raya: 2 = con número, 1 = intermedia, 0 = menor (se saltea si quedan apretadas)
    val minimoMenor = 7.dp.toPx()
    val rayasX = ArrayList<Float>()
    val rayasNivel = ArrayList<Int>()
    val numeros = ArrayList<Pair<TextLayoutResult, Offset>>()
    fun raya(v: Float, nivel: Int) {
        rayasX += x(v)
        rayasNivel += nivel
    }
    var orden = 0
    fun numero(v: Float, texto: String) {
        val m = medidor.measure(texto, estilo)
        val deArriba = lista || orden % 2 == 0
        orden++
        numeros += m to Offset(x(v) - m.size.width / 2f, if (deArriba) yNumArriba else yNumAbajo)
    }
    when (banda) {
        Banda.FM -> {
            val conMedios = (x1 - x0) * 0.5f / 20.5f >= minimoMenor
            val conEnteros = (x1 - x0) / 20.5f >= minimoMenor * 0.7f || paso == 1
            var f = 88
            while (f <= 108) {
                val conNumero = (f - 88) % paso == 0
                if (conNumero) {
                    raya(f.toFloat(), 2)
                    numero(f.toFloat(), f.toString())
                } else if (conEnteros) {
                    raya(f.toFloat(), 1)
                }
                if (f < 108 && conMedios) raya(f + 0.5f, 0)
                f++
            }
        }
        Banda.AM -> {
            val conMenores = (x1 - x0) * 50f / 1180f >= minimoMenor
            var f = 550
            while (f <= 1700) {
                when {
                    f % 100 == 0 && f % paso == 0 -> {
                        raya(f.toFloat(), 2)
                        numero(f.toFloat(), (f / 10).toString())
                    }
                    f % 100 == 0 -> raya(f.toFloat(), 1)
                    conMenores -> raya(f.toFloat(), 0)
                }
                f += 50
            }
        }
        Banda.WEB, Banda.YT -> {
            val total = emisoras.size.coerceAtLeast(1)
            val cada = when {
                total <= 30 -> 1
                total <= 150 -> 5
                else -> 10
            }
            var i = 0
            while (i < total) {
                val grande = i % (cada * 5) == 0
                raya(i.toFloat(), if (grande) 2 else 0)
                if (grande) numero(i.toFloat(), (i + 1).toString())
                i += cada
            }
        }
    }
    val nRayas = rayasX.size
    val rx = FloatArray(nRayas) { rayasX[it] }
    val rNivel = IntArray(nRayas) { rayasNivel[it] }
    val anchoMayor = 2.4.dp.toPx()
    val anchoMedio = 1.4.dp.toPx()
    val anchoMenor = 0.9.dp.toPx()
    val largoMedio = largo * 0.68f
    val largoMenor = largo * 0.42f
    val colorMedio = digito.copy(alpha = 0.70f)
    val colorMenor = digito.copy(alpha = 0.38f)
    val anchoBase = 1.dp.toPx()

    // Puntitos de las radios: verdes/celestes (color del tema) si se pueden escuchar, aro gris si no
    val mostrarPuntos = !lista || emisoras.size <= 150
    val nPuntos = if (mostrarPuntos) emisoras.size else 0
    val px = FloatArray(nPuntos) { x(posicionEnDial(emisoras[it], emisoras)) }
    val pOn = BooleanArray(nPuntos) { emisoras[it].tieneSenal && emisoras[it].id !in apagadas }
    // Chicos y nítidos; solo la radio que está bajo la aguja lleva un halito
    val radioPunto = (carril * 0.2f).coerceIn(1.6.dp.toPx(), 2.6.dp.toPx())
    val halo = linea.copy(alpha = 0.30f)
    val alcanceHalo = 4.dp.toPx()
    val aroApagado = Stroke(1.2.dp.toPx())

    // ---------------------------------------------------------------- Frente de la radio
    val frente = Brush.verticalGradient(listOf(Retro.marcoClaro, Retro.marcoOscuro))
    val formaFrente = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(radioFrente))) }
    // Cepillado: rayitas horizontales finísimas, claras y oscuras alternadas (como el aluminio de las perillas)
    val cepilloClaro = Path()
    val cepilloOscuro = Path()
    run {
        val paso = 1.5.dp.toPx()
        var y = paso
        var n = 0
        while (y < h) {
            val p = if (n % 2 == 0) cepilloClaro else cepilloOscuro
            p.moveTo(0f, y)
            p.lineTo(w, y)
            y += paso
            n++
        }
    }
    val trazoCepillo = Stroke(0.6.dp.toPx())
    val filoFrente = Stroke(1.dp.toPx())

    // ---------------------------------------------------------------- Teclas ‹ ›
    val conTeclas = margen >= 20.dp.toPx() && gh > 16.dp.toPx()
    val anchoTecla = (margen * 0.68f).coerceAtMost(34.dp.toPx())
    val altoTecla = (gh * 0.62f).coerceIn(minOf(anchoTecla * 1.2f, gh), minOf(76.dp.toPx(), gh))
    val radioTecla = CornerRadius(anchoTecla * 0.24f)
    val teclaY = (h - altoTecla) / 2f
    val teclaIzqX = margen / 2f - anchoTecla / 2f
    val teclaDerX = w - margen / 2f - anchoTecla / 2f
    val tamTecla = Size(anchoTecla, altoTecla)
    val cuerpoTecla = Brush.verticalGradient(
        listOf(lerp(visor, Color.White, 0.16f), lerp(visor, Color.Black, 0.32f)),
        startY = teclaY, endY = teclaY + altoTecla,
    )
    val brilloTecla = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.10f), Color.Transparent),
        startY = teclaY, endY = teclaY + altoTecla * 0.5f,
    )
    val aroTecla = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.42f), Color.Black.copy(alpha = 0.50f)),
        startY = teclaY, endY = teclaY + altoTecla,
    )
    val trazoAroTecla = Stroke(1.4.dp.toPx())
    // La ranura de la flecha: misma forma y lugar que el chevron que pinta FlechaSalto encima
    val altoFlecha = minOf(22.dp.toPx(), h * 0.30f)
    val anchoFlecha = altoFlecha * 0.5f
    fun chevron(cx: Float, sentido: Int) = Path().apply {
        val punta = cx + sentido * anchoFlecha / 2f
        val atras = cx - sentido * anchoFlecha / 2f
        moveTo(atras, h / 2f - altoFlecha / 2f)
        lineTo(punta, h / 2f)
        lineTo(atras, h / 2f + altoFlecha / 2f)
    }
    val flechaIzq = chevron(margen / 2f, -1)
    val flechaDer = chevron(w - margen / 2f, 1)
    val flechas = arrayOf(flechaIzq, flechaDer)
    val teclasX = floatArrayOf(teclaIzqX, teclaDerX)
    val trazoRanura = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val subeRanura = -1.dp.toPx()
    val bajaFilo = 1.2.dp.toPx()

    // ---------------------------------------------------------------- Ventana de vidrio
    val esqVidrio = CornerRadius(radioVidrio)
    val origenVidrio = Offset(gx0, gy0)
    val tamVidrio = Size(gw, gh)
    val rebaje = Brush.verticalGradient(
        listOf(Color.Black.copy(alpha = 0.55f), Color.White.copy(alpha = 0.18f)),
        startY = gy0 - 2.dp.toPx(), endY = gy1 + 2.dp.toPx(),
    )
    val afueraRebaje = 1.5.dp.toPx()
    val trazoRebaje = Stroke(2.dp.toPx())
    val centroLuz = ((yCarril - gy0) / gh).coerceIn(0.2f, 0.8f)
    val luzFondo = Brush.verticalGradient(
        0f to Color.Transparent,
        centroLuz to digito.copy(alpha = 0.13f),
        1f to Color.Transparent,
        startY = gy0, endY = gy1,
    )
    val luzCentro = Brush.radialGradient(
        listOf(digito.copy(alpha = 0.09f), Color.Transparent),
        center = Offset((gx0 + gx1) / 2f, yCarril), radius = (gw * 0.5f).coerceAtLeast(1f),
    )
    val vineta = Brush.horizontalGradient(
        0f to Color.Black.copy(alpha = 0.50f),
        0.16f to Color.Transparent,
        0.84f to Color.Transparent,
        1f to Color.Black.copy(alpha = 0.50f),
        startX = gx0, endX = gx1,
    )
    val altoSombra = gh * 0.22f
    val sombraArriba = Brush.verticalGradient(
        listOf(Color.Black.copy(alpha = 0.50f), Color.Transparent),
        startY = gy0, endY = gy0 + altoSombra,
    )
    val brilloVidrio = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.07f), Color.Transparent),
        startY = gy0, endY = gy0 + gh * 0.45f,
    )
    val franjaReflejo = Brush.linearGradient(
        listOf(Color.Transparent, Color.White.copy(alpha = 0.05f), Color.Transparent),
        start = Offset(gx0 + gw * 0.12f, gy0), end = Offset(gx0 + gw * 0.42f, gy1),
    )
    val bordeVidrio = Stroke(1.dp.toPx())

    // ---------------------------------------------------------------- Aguja
    val anchoAguja = (letra * 0.14f).coerceIn(2.5.dp.toPx(), 4.dp.toPx())
    val salida = hueco * 0.7f
    val yAgujaA = yBaseArriba - salida
    val yAgujaB = yBaseAbajo + salida
    val corrSombra = 1.5.dp.toPx()
    val sombraAguja = Color.Black.copy(alpha = 0.40f)
    val haloAguja = aguja.copy(alpha = 0.25f)
    val filoAguja = Color.White.copy(alpha = 0.40f)
    val anchoFilo = (anchoAguja * 0.28f).coerceAtLeast(1f)

    return onDrawBehind {
        // 1. Frente
        drawPath(formaFrente, frente)
        clipPath(formaFrente) {
            drawPath(cepilloClaro, Color.White.copy(alpha = 0.035f), style = trazoCepillo)
            drawPath(cepilloOscuro, Color.Black.copy(alpha = 0.045f), style = trazoCepillo)
        }
        drawRoundRect(
            Color.White.copy(alpha = 0.10f), Offset(0.5f, 0.5f), Size(w - 1f, h - 1f),
            CornerRadius(radioFrente), style = filoFrente,
        )

        // 2. Teclas
        if (conTeclas) {
            for (lx in teclasX) {
                drawRoundRect(Color.Black.copy(alpha = 0.18f), Offset(lx - 1.5f, teclaY + 3f), Size(anchoTecla + 3f, altoTecla + 2f), radioTecla)
                drawRoundRect(Color.Black.copy(alpha = 0.35f), Offset(lx, teclaY + 2f), tamTecla, radioTecla)
                drawRoundRect(cuerpoTecla, Offset(lx, teclaY), tamTecla, radioTecla)
                drawRoundRect(brilloTecla, Offset(lx, teclaY), tamTecla, radioTecla)
                drawRoundRect(aroTecla, Offset(lx, teclaY), tamTecla, radioTecla, style = trazoAroTecla)
            }
            for (f in flechas) {
                translate(top = subeRanura) { drawPath(f, Color.Black.copy(alpha = 0.55f), style = trazoRanura) }
                translate(top = bajaFilo) { drawPath(f, Color.White.copy(alpha = 0.16f), style = trazoRanura) }
            }
        }

        // 3. Ventana hundida
        drawRoundRect(
            rebaje, Offset(gx0 - afueraRebaje, gy0 - afueraRebaje),
            Size(gw + 2 * afueraRebaje, gh + 2 * afueraRebaje), CornerRadius(radioVidrio + afueraRebaje), style = trazoRebaje,
        )
        drawRoundRect(visor, origenVidrio, tamVidrio, esqVidrio)
        drawRoundRect(luzFondo, origenVidrio, tamVidrio, esqVidrio)
        drawRoundRect(luzCentro, origenVidrio, tamVidrio, esqVidrio)
        drawRoundRect(vineta, origenVidrio, tamVidrio, esqVidrio)
        drawRoundRect(sombraArriba, origenVidrio, Size(gw, altoSombra), esqVidrio)

        // 4. Escala impresa
        drawLine(escala, Offset(x0 - 2f, yBaseArriba), Offset(x1 + 2f, yBaseArriba), anchoBase)
        drawLine(escala, Offset(x0 - 2f, yBaseAbajo), Offset(x1 + 2f, yBaseAbajo), anchoBase)
        for (i in 0 until nRayas) {
            val xr = rx[i]
            val nivel = rNivel[i]
            val color = if (nivel == 2) digito else if (nivel == 1) colorMedio else colorMenor
            val l = if (nivel == 2) largo else if (nivel == 1) largoMedio else largoMenor
            val grosor = if (nivel == 2) anchoMayor else if (nivel == 1) anchoMedio else anchoMenor
            drawLine(color, Offset(xr, yBaseArriba), Offset(xr, yBaseArriba + l), grosor)
            drawLine(color, Offset(xr, yBaseAbajo - l), Offset(xr, yBaseAbajo), grosor)
        }
        for (i in numeros.indices) {
            val (m, o) = numeros[i]
            drawText(m, topLeft = o)
        }
        val ax = x(valor())
        var cercano = -1
        var distCercano = alcanceHalo
        for (i in 0 until nPuntos) {
            val c = Offset(px[i], yCarril)
            if (pOn[i]) {
                drawCircle(linea, radioPunto, c)
                val d = kotlin.math.abs(px[i] - ax)
                if (d <= distCercano) {
                    distCercano = d
                    cercano = i
                }
            } else {
                drawCircle(sinSenal, radioPunto * 0.9f, c, style = aroApagado)
            }
        }
        if (cercano >= 0) {
            val c = Offset(px[cercano], yCarril)
            drawCircle(halo, radioPunto * 2.6f, c)
            drawCircle(linea, radioPunto * 1.3f, c)
        }

        // 5. Aguja
        drawLine(sombraAguja, Offset(ax + corrSombra, yAgujaA + corrSombra), Offset(ax + corrSombra, yAgujaB + corrSombra), anchoAguja, cap = StrokeCap.Round)
        drawLine(haloAguja, Offset(ax, yAgujaA), Offset(ax, yAgujaB), anchoAguja * 3.2f, cap = StrokeCap.Round)
        drawLine(aguja, Offset(ax, yAgujaA), Offset(ax, yAgujaB), anchoAguja, cap = StrokeCap.Round)
        drawLine(filoAguja, Offset(ax - anchoAguja * 0.2f, yAgujaA), Offset(ax - anchoAguja * 0.2f, yAgujaB), anchoFilo, cap = StrokeCap.Round)

        // 6. Reflejos del vidrio y su borde
        drawRoundRect(brilloVidrio, origenVidrio, tamVidrio, esqVidrio)
        drawRoundRect(franjaReflejo, origenVidrio, tamVidrio, esqVidrio)
        drawRoundRect(Color.Black, origenVidrio, tamVidrio, esqVidrio, style = bordeVidrio)
        drawLine(
            Color.White.copy(alpha = 0.10f), Offset(gx0 + radioVidrio, gy1 - 1.5f), Offset(gx1 - radioVidrio, gy1 - 1.5f), 1f,
        )
    }
}
