package uy.adrian.miradio.ui

import kotlin.math.abs
import kotlin.math.hypot

/*
 * Acomodo de los bloques de la pantalla principal: que nunca queden encimados.
 * Todo es puro (sin Android): entra un mapa de cajas, sale otro. Se prueba en AcomodoTest.
 */

/** Lo mínimo que puede medir un bloque para seguir siendo usable (proporción del área). */
const val MIN_W = 0.14f
const val MIN_H = 0.10f

/** Distancia a la que un borde se pega a otro al arrastrar con el dedo (proporción del área). */
const val IMAN = 0.02f

/** Lo que se mueve o estira un bloque por cada flecha del control remoto (proporción del área). */
const val PASO_TV = 0.04f

/** Imán con el control remoto: menos de la mitad del paso, así un paso nunca queda "atrapado" por el imán. */
const val IMAN_TV = 0.01f

/** Tolerancia para decir que dos cajas se tocan sin encimarse. */
private const val EPS = 1e-4f

/** Si dos cajas se enciman (tocarse por el borde no cuenta). */
fun seEnciman(a: Caja, b: Caja, tolerancia: Float = EPS): Boolean =
    minOf(a.x + a.w, b.x + b.w) - maxOf(a.x, b.x) > tolerancia &&
        minOf(a.y + a.h, b.y + b.h) - maxOf(a.y, b.y) > tolerancia

/** Como coerceIn, pero si el rango quedó al revés por redondeo no explota: usa el mínimo. */
internal fun Float.entre(minimo: Float, maximo: Float): Float = if (maximo < minimo) minimo else coerceIn(minimo, maximo)

private val Caja.area get() = w * h
private val Caja.cx get() = x + w / 2f
private val Caja.cy get() = y + h / 2f

/** Lleva una caja a algo válido: tamaño entre el mínimo y el área, y adentro del área. */
fun normalizar(c: Caja): Caja {
    fun ok(v: Float, siNo: Float) = if (v.isNaN() || v.isInfinite()) siNo else v
    val w = ok(c.w, MIN_W).coerceIn(MIN_W, 1f)
    val h = ok(c.h, MIN_H).coerceIn(MIN_H, 1f)
    return Caja(ok(c.x, 0f).coerceIn(0f, 1f - w), ok(c.y, 0f).coerceIn(0f, 1f - h), w, h)
}

/**
 * Deja las cajas sin encimarse y adentro del área.
 *
 * - [manda] (el bloque que se acaba de mover o estirar) queda donde está.
 * - Cada bloque pisado mira sus salidas: correrse a un lugar libre, achicarse para entrar en lo libre,
 *   o correrse empujando a otros (que a su vez se corren, en cascada). Gana la que menos desarma la
 *   pantalla en total: lo que se mueven todos más lo que se achican (pesado por [PESO_ACHICAR]).
 * - Nunca bajan de [MIN_W] x [MIN_H]. Último recurso: el hueco libre más grande. Si ni así, se reparten
 *   en la franja libre más grande al lado del que manda (y solo si ni eso hay, el que manda cede un poco).
 *
 * Con [manda] = null (diseños guardados que vinieron encimados) se queda quieto el más grande.
 */
fun acomodar(cajas: Map<Bloque, Caja>, manda: Bloque?): Map<Bloque, Caja> {
    if (cajas.isEmpty()) return cajas
    val norm = cajas.mapValues { normalizar(it.value) }
    val jefe = manda?.takeIf { it in norm }
    // Primero los que más pisa el que manda; si no hay jefe, primero los más grandes
    val orden = norm.keys.filter { it != jefe }.sortedWith(
        compareByDescending<Bloque> { b -> jefe?.let { pisada(norm.getValue(it), norm.getValue(b)) } ?: 0f }
            .thenByDescending { norm.getValue(it).area }
            .thenBy { it.ordinal },
    )
    val inicio = if (jefe != null) mapOf(jefe to norm.getValue(jefe)) else emptyMap()
    val resultado = resolver(norm, inicio, orden, buscar = true)?.first ?: repartir(norm, jefe ?: orden.first())
    // Mismo orden de claves que vino
    return norm.keys.associateWith { resultado.getValue(it) }
}

/** Cuánto pesa achicar un bloque frente a moverlo (área perdida contra distancia recorrida). */
private const val PESO_ACHICAR = 2f

private fun pisada(a: Caja, b: Caja): Float =
    (minOf(a.x + a.w, b.x + b.w) - maxOf(a.x, b.x)).coerceAtLeast(0f) *
        (minOf(a.y + a.h, b.y + b.h) - maxOf(a.y, b.y)).coerceAtLeast(0f)

private fun costo(antes: Caja, despues: Caja): Float =
    hypot(despues.cx - antes.cx, despues.cy - antes.cy) + PESO_ACHICAR * (antes.area - despues.area).coerceAtLeast(0f)

/**
 * Ubica en cascada los [pendientes] sin pisar a los ya [puestos]. Devuelve las cajas y lo que costó,
 * o null si alguno no encontró lugar. Con [buscar], en cada bloque prueba sus salidas simulando el resto
 * y se queda con la de menor costo total; sin [buscar], elige cada una por su propio costo.
 */
private fun resolver(
    norm: Map<Bloque, Caja>,
    puestos: Map<Bloque, Caja>,
    pendientes: List<Bloque>,
    buscar: Boolean,
): Pair<Map<Bloque, Caja>, Float>? {
    val puestas = LinkedHashMap(puestos)
    val faltan = pendientes.toMutableList()
    var total = 0f
    while (faltan.isNotEmpty()) {
        // Cascada: primero los que están pisados por alguno ya ubicado
        val b = faltan.firstOrNull { p -> puestas.values.any { seEnciman(it, norm.getValue(p)) } } ?: faltan.first()
        faltan.remove(b)
        val c = norm.getValue(b)
        val obstaculos = puestas.values.toList()
        if (obstaculos.none { seEnciman(it, c) }) {
            puestas[b] = c
            continue
        }
        val salidas = salidas(c, obstaculos, faltan.map { norm.getValue(it) })
        if (salidas.isEmpty()) return null
        val elegida = if (!buscar || salidas.size == 1) {
            salidas.minBy { costo(c, it) }
        } else {
            salidas.minBy { s ->
                val resto = resolver(norm, puestas + (b to s), faltan, buscar = false)
                costo(c, s) + (resto?.second ?: 1000f)
            }
        }
        puestas[b] = elegida
        total += costo(c, elegida)
    }
    return puestas to total
}

/**
 * Las salidas posibles de [c] sin pisar [puestas]: lo más cerca posible a tamaño completo o achicado lo justo,
 * primero sin tocar a las [quietas] (bloques que todavía no se movieron) y después empujándolas.
 * Si no hay ninguna, el hueco libre más grande.
 */
private fun salidas(c: Caja, puestas: List<Caja>, quietas: List<Caja>): List<Caja> {
    val libresDeTodo = huecosLibres(puestas + quietas)
    val libresDePuestas = huecosLibres(puestas)
    val lista = listOfNotNull(
        mejorEn(c, libresDeTodo, achicando = false),
        mejorEn(c, libresDeTodo, achicando = true),
        mejorEn(c, libresDePuestas, achicando = false),
        mejorEn(c, libresDePuestas, achicando = true),
    ).distinct()
    if (lista.isNotEmpty()) return lista
    // Último recurso: el hueco más grande, si al menos sirve de algo
    val grande = libresDePuestas.maxByOrNull { it.area } ?: return emptyList()
    if (grande.w < MIN_W * 0.5f || grande.h < MIN_H * 0.5f) return emptyList()
    val w = minOf(c.w, grande.w)
    val h = minOf(c.h, grande.h)
    return listOf(
        Caja(
            (c.cx - w / 2f).entre(grande.x, grande.x + grande.w - w),
            (c.cy - h / 2f).entre(grande.y, grande.y + grande.h - h),
            w, h,
        ),
    )
}

/**
 * El lugar más cercano para [c] dentro de alguno de los [huecos]. Sin [achicando], solo donde entra entero;
 * [achicando], donde haya que achicarlo lo menos posible (sin bajar del mínimo).
 */
private fun mejorEn(c: Caja, huecos: List<Caja>, achicando: Boolean): Caja? {
    var mejor: Caja? = null
    var mejorPerdida = Float.MAX_VALUE
    var mejorDistancia = Float.MAX_VALUE
    for (r in huecos) {
        val w = minOf(c.w, r.w)
        val h = minOf(c.h, r.h)
        if (w < MIN_W - EPS || h < MIN_H - EPS) continue
        val perdida = c.area - w * h
        if (!achicando && perdida > EPS) continue
        // Lo más cerca posible de donde estaba (por el centro)
        val x = (c.cx - w / 2f).entre(r.x, r.x + r.w - w)
        val y = (c.cy - h / 2f).entre(r.y, r.y + r.h - h)
        val distancia = hypot(x + w / 2f - c.cx, y + h / 2f - c.cy)
        val esMejor = perdida < mejorPerdida - EPS ||
            (abs(perdida - mejorPerdida) <= EPS && distancia < mejorDistancia - 1e-6f)
        if (esMejor) {
            mejor = Caja(x, y, w, h)
            mejorPerdida = perdida
            mejorDistancia = distancia
        }
    }
    return mejor
}

/**
 * Rectángulos del área que no pisan ningún obstáculo. Se arman con los bordes de los obstáculos
 * y del área como cortes; entre ellos están todos los huecos máximos.
 */
private fun huecosLibres(obstaculos: List<Caja>): List<Caja> {
    fun cortes(valores: List<Float>): List<Float> {
        val ordenados = (valores + 0f + 1f).map { it.coerceIn(0f, 1f) }.sorted()
        val unicos = ArrayList<Float>()
        for (v in ordenados) if (unicos.isEmpty() || v - unicos.last() > 1e-5f) unicos.add(v)
        return unicos
    }
    val xs = cortes(obstaculos.flatMap { listOf(it.x, it.x + it.w) })
    val ys = cortes(obstaculos.flatMap { listOf(it.y, it.y + it.h) })
    val libres = ArrayList<Caja>()
    for (i in xs.indices) for (j in i + 1 until xs.size) {
        for (k in ys.indices) for (l in k + 1 until ys.size) {
            val r = Caja(xs[i], ys[k], xs[j] - xs[i], ys[l] - ys[k])
            if (obstaculos.none { seEnciman(it, r) }) libres.add(r)
        }
    }
    return libres
}

/**
 * Plan B, que nunca falla: el que manda queda (o cede lo mínimo si ocupa casi todo) y los demás
 * se reparten en partes iguales en la franja libre más grande que tiene al lado.
 */
private fun repartir(norm: Map<Bloque, Caja>, jefe: Bloque): Map<Bloque, Caja> {
    var j = norm.getValue(jefe)
    val otros = norm.keys.filter { it != jefe }
    val n = otros.size
    if (n == 0) return mapOf(jefe to j)

    // Franja + si va parada (los bloques se apilan uno arriba del otro)
    fun franjas(j: Caja) = listOf(
        Caja(0f, 0f, j.x, 1f) to true,
        Caja(j.x + j.w, 0f, 1f - j.x - j.w, 1f) to true,
        Caja(0f, 0f, 1f, j.y) to false,
        Caja(0f, j.y + j.h, 1f, 1f - j.y - j.h) to false,
    )
    fun sirve(f: Caja, parada: Boolean) =
        if (parada) f.w >= MIN_W - EPS && f.h / n >= MIN_H - EPS
        else f.h >= MIN_H - EPS && f.w / n >= MIN_W - EPS

    var elegida = franjas(j).filter { (f, p) -> sirve(f, p) }.maxByOrNull { it.first.area }
    if (elegida == null) {
        // Ocupa casi todo el ancho y el alto: cede una franja angosta del costado que más tenga
        val izquierda = j.x
        val derecha = 1f - j.x - j.w
        j = if (izquierda >= derecha) Caja(MIN_W, j.y, j.x + j.w - MIN_W, j.h)
        else Caja(j.x, j.y, 1f - MIN_W - j.x, j.h)
        elegida = franjas(j).filter { (f, p) -> sirve(f, p) }.maxBy { it.first.area }
    }
    val (f, parada) = elegida
    val enOrden = if (parada) otros.sortedBy { norm.getValue(it).cy } else otros.sortedBy { norm.getValue(it).cx }
    val salida = LinkedHashMap<Bloque, Caja>()
    salida[jefe] = j
    enOrden.forEachIndexed { i, b ->
        salida[b] = if (parada) Caja(f.x, f.y + f.h * i / n, f.w, f.h / n)
        else Caja(f.x + f.w * i / n, f.y, f.w / n, f.h)
    }
    return salida
}

// ---------------------------------------------------------------- Pasos del control remoto

/** Mueve la caja [dx], [dy] (sin salirse del área). El imán y el acomodo se aplican después, afuera. */
fun moverPaso(c: Caja, dx: Float, dy: Float): Caja =
    c.copy(x = (c.x + dx).entre(0f, 1f - c.w), y = (c.y + dy).entre(0f, 1f - c.h))

/** Si conviene estirar esta caja por su borde izquierdo (su centro está en la mitad derecha del área). */
fun estiraPorIzquierda(c: Caja): Boolean = c.cx >= 0.5f

/** Si conviene estirar esta caja por su borde de arriba (su centro está en la mitad de abajo del área). */
fun estiraPorArriba(c: Caja): Boolean = c.cy >= 0.5f

/**
 * Paso del control remoto: la caja crece hacia la flecha. [dx] y [dy] son la flecha apretada (más es derecha / abajo).
 * Los lados se deciden afuera (con [estiraPorIzquierda] y [estiraPorArriba], al entrar al paso, para que no cambien
 * a mitad del paso). Con [porIzquierda] el borde derecho queda fijo y la flecha izquierda agranda; si no, el borde
 * izquierdo queda fijo y la flecha derecha agranda. Igual en vertical con [porArriba]. La flecha contraria achica.
 * Nunca baja de [MIN_W] x [MIN_H] ni se sale del área.
 */
fun estirarHacia(c: Caja, dx: Float, dy: Float, porIzquierda: Boolean, porArriba: Boolean): Caja {
    val n = normalizar(c)
    var x = n.x; var y = n.y; var w = n.w; var h = n.h
    if (dx != 0f) {
        if (porIzquierda) {
            val derecha = n.x + n.w
            w = (n.w - dx).entre(minOf(MIN_W, derecha), derecha)
            x = derecha - w
        } else {
            w = (n.w + dx).entre(minOf(MIN_W, 1f - n.x), 1f - n.x)
        }
    }
    if (dy != 0f) {
        if (porArriba) {
            val abajo = n.y + n.h
            h = (n.h - dy).entre(minOf(MIN_H, abajo), abajo)
            y = abajo - h
        } else {
            h = (n.h + dy).entre(minOf(MIN_H, 1f - n.y), 1f - n.y)
        }
    }
    return Caja(x, y, w, h)
}

/** Estira desde una esquina (con el dedo): la esquina opuesta queda quieta y no baja del mínimo. */
fun estirarCaja(c: Caja, izquierda: Boolean, arriba: Boolean, dx: Float, dy: Float): Caja {
    var x = c.x; var y = c.y; var w = c.w; var h = c.h
    // "entre" en vez de coerceIn: si la caja vino más chica que el mínimo, no explota
    if (izquierda) {
        val nx = (c.x + dx).entre(0f, c.x + c.w - MIN_W)
        w = c.x + c.w - nx; x = nx
    } else {
        w = (c.w + dx).entre(minOf(MIN_W, 1f - c.x), 1f - c.x)
    }
    if (arriba) {
        val ny = (c.y + dy).entre(0f, c.y + c.h - MIN_H)
        h = c.y + c.h - ny; y = ny
    } else {
        h = (c.h + dy).entre(minOf(MIN_H, 1f - c.y), 1f - c.y)
    }
    return Caja(x, y, w, h)
}

// ---------------------------------------------------------------- Imán

/** Caja después de pegarse, con las líneas guía a mostrar (x verticales, y horizontales). */
data class Imantado(val caja: Caja, val guiasX: List<Float>, val guiasY: List<Float>)

private fun objetivosX(otras: Collection<Caja>) = listOf(0f, 1f) + otras.flatMap { listOf(it.x, it.x + it.w) }
private fun objetivosY(otras: Collection<Caja>) = listOf(0f, 1f) + otras.flatMap { listOf(it.y, it.y + it.h) }

/** El corrimiento más chico que pega alguno de [bordes] a algún [objetivos], o 0 si ninguno está cerca. */
private fun ajuste(bordes: List<Float>, objetivos: List<Float>, umbral: Float): Float {
    var mejor = 0f
    var distancia = umbral
    for (b in bordes) for (o in objetivos) {
        val d = abs(o - b)
        if (d <= distancia) {
            distancia = d
            mejor = o - b
        }
    }
    return mejor
}

private fun guias(bordes: List<Float>, objetivos: List<Float>): List<Float> =
    objetivos.filter { o -> bordes.any { abs(it - o) < 1e-4f } }.distinct()

/** Al mover: el bloque entero se corre para que un borde quede pegado a otro cercano. */
fun imantarMover(c: Caja, otras: Collection<Caja>, umbral: Float = IMAN): Imantado {
    val ox = objetivosX(otras)
    val oy = objetivosY(otras)
    val x = (c.x + ajuste(listOf(c.x, c.x + c.w), ox, umbral)).coerceIn(0f, 1f - c.w)
    val y = (c.y + ajuste(listOf(c.y, c.y + c.h), oy, umbral)).coerceIn(0f, 1f - c.h)
    val r = Caja(x, y, c.w, c.h)
    return Imantado(r, guias(listOf(r.x, r.x + r.w), ox), guias(listOf(r.y, r.y + r.h), oy))
}

/** Al estirar: solo se pegan los bordes que se están moviendo, sin bajar del tamaño mínimo. */
fun imantarEstirar(c: Caja, izquierda: Boolean, arriba: Boolean, otras: Collection<Caja>, umbral: Float = IMAN): Imantado {
    val ox = objetivosX(otras)
    val oy = objetivosY(otras)
    var x = c.x; var y = c.y; var w = c.w; var h = c.h
    if (izquierda) {
        val nx = x + ajuste(listOf(x), ox, umbral)
        if (c.x + c.w - nx >= MIN_W - EPS && nx >= 0f) { w = c.x + c.w - nx; x = nx }
    } else {
        val nw = w + ajuste(listOf(x + w), ox, umbral)
        if (nw >= MIN_W - EPS && x + nw <= 1f + EPS) w = nw.coerceAtMost(1f - x)
    }
    if (arriba) {
        val ny = y + ajuste(listOf(y), oy, umbral)
        if (c.y + c.h - ny >= MIN_H - EPS && ny >= 0f) { h = c.y + c.h - ny; y = ny }
    } else {
        val nh = h + ajuste(listOf(y + h), oy, umbral)
        if (nh >= MIN_H - EPS && y + nh <= 1f + EPS) h = nh.coerceAtMost(1f - y)
    }
    val r = Caja(x, y, w, h)
    val bx = listOf(if (izquierda) r.x else r.x + r.w)
    val by = listOf(if (arriba) r.y else r.y + r.h)
    return Imantado(r, guias(bx, ox), guias(by, oy))
}
