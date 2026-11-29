package uy.adrian.miradio

object Config {
    const val USER_AGENT = "MiRadio/0.1 (Android; radio para papa)"

    /**
     * Nuestra "API" de radios uruguayas: un JSON con nombre, banda, frecuencia y ciudad.
     * Viene adentro de la app (assets/catalogo_uruguay.json).
     * Si lo subís a GitHub (repo público), pegá acá la URL "raw" y la app lo baja
     * cada 3 días; así podés corregir radios sin reinstalar nada.
     */
    const val CATALOGO_URL = ""

    /** Cada cuánto se vuelve a bajar la lista de emisoras (ahorra datos). */
    const val CACHE_HORAS = 72L

    /** Si la radio queda en pausa más de esto, se corta la conexión para no gastar datos. */
    const val CORTAR_PAUSA_MS = 30_000L
}
