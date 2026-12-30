package ec.jat.tv

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Todo lo que guarda la app.
 * Regla JAT: lo que guarda la app queda también en un archivo que sobrevive si se
 * desinstala la app: Descargas/TVJAT/respaldo_tv_jat.json (lista completa + favoritos).
 */
object Datos {

    const val LISTA_ECUADOR = "https://iptv-org.github.io/iptv/countries/ec.m3u"
    const val LISTA_ESPANOL = "https://iptv-org.github.io/iptv/languages/spa.m3u"

    /** Listas gratis y legales en español latino (nombre → enlace). */
    val LISTAS_LATINAS = listOf(
        "🍿 Pluto TV México (cine, series, novelas)" to "https://raw.githubusercontent.com/BuddyChewChew/pluto/main/pluto_mx.m3u",
        "🍿 Pluto TV Argentina" to "https://raw.githubusercontent.com/BuddyChewChew/pluto/main/pluto_ar.m3u",
        "🍿 Pluto TV Chile" to "https://raw.githubusercontent.com/BuddyChewChew/pluto/main/pluto_cl.m3u",
        "🇲🇽 Canales de México" to "https://raw.githubusercontent.com/iptv-org/iptv/master/streams/mx.m3u",
        "🇨🇴 Canales de Colombia" to "https://raw.githubusercontent.com/iptv-org/iptv/master/streams/co.m3u",
        "🇦🇷 Canales de Argentina" to "https://raw.githubusercontent.com/iptv-org/iptv/master/streams/ar.m3u",
        "🇨🇱 Canales de Chile" to "https://raw.githubusercontent.com/iptv-org/iptv/master/streams/cl.m3u",
        "🇵🇪 Canales de Perú" to "https://raw.githubusercontent.com/iptv-org/iptv/master/streams/pe.m3u",
        "🇻🇪 Canales de Venezuela" to "https://raw.githubusercontent.com/iptv-org/iptv/master/streams/ve.m3u"
    )
    private const val PREFS = "tvjat"
    private const val ARCHIVO_LISTA = "lista.m3u"
    const val NOMBRE_RESPALDO = "respaldo_tv_jat.json"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---------- lista actual ----------
    fun textoLista(ctx: Context): String? {
        val f = File(ctx.filesDir, ARCHIVO_LISTA)
        return if (f.exists()) f.readText() else null
    }

    fun nombreLista(ctx: Context): String = prefs(ctx).getString("nombreLista", "") ?: ""
    fun fuenteLista(ctx: Context): String = prefs(ctx).getString("fuente", "") ?: ""

    fun guardarLista(ctx: Context, texto: String, nombre: String, fuente: String) {
        File(ctx.filesDir, ARCHIVO_LISTA).writeText(texto)
        prefs(ctx).edit().putString("nombreLista", nombre).putString("fuente", fuente)
            .putString("caidos", "[]").putString("fechaRevision", "").apply()
        agregarReciente(ctx, nombre, fuente)
        guardarRespaldo(ctx)
    }

    // ---------- listas usadas antes (solo las que vienen de internet) ----------
    fun recientes(ctx: Context): List<Pair<String, String>> {
        val arr = try { JSONArray(prefs(ctx).getString("recientes", "[]") ?: "[]") } catch (e: Exception) { JSONArray() }
        return (0 until arr.length()).mapNotNull {
            val o = arr.optJSONObject(it) ?: return@mapNotNull null
            o.optString("nombre") to o.optString("fuente")
        }
    }

    private fun agregarReciente(ctx: Context, nombre: String, fuente: String) {
        if (!fuente.startsWith("http")) return
        val lista = recientes(ctx).filter { it.second != fuente }.toMutableList()
        lista.add(0, nombre to fuente)
        val arr = JSONArray()
        lista.take(10).forEach { arr.put(JSONObject().put("nombre", it.first).put("fuente", it.second)) }
        prefs(ctx).edit().putString("recientes", arr.toString()).apply()
    }

    // ---------- favoritos ----------
    fun favoritos(ctx: Context): MutableSet<String> {
        val arr = try { JSONArray(prefs(ctx).getString("favoritos", "[]") ?: "[]") } catch (e: Exception) { JSONArray() }
        return (0 until arr.length()).map { arr.optString(it) }.toMutableSet()
    }

    fun cambiarFavorito(ctx: Context, url: String): Boolean {
        val f = favoritos(ctx)
        val ahora = if (f.contains(url)) { f.remove(url); false } else { f.add(url); true }
        prefs(ctx).edit().putString("favoritos", JSONArray(f.toList()).toString()).apply()
        guardarRespaldo(ctx)
        return ahora
    }

    // ---------- canales que no responden (revisión) ----------
    fun caidos(ctx: Context): Set<String> {
        val arr = try { JSONArray(prefs(ctx).getString("caidos", "[]") ?: "[]") } catch (e: Exception) { JSONArray() }
        return (0 until arr.length()).map { arr.optString(it) }.toSet()
    }
    /** El canal volvió a funcionar: deja de estar marcado. */
    fun quitarCaido(ctx: Context, url: String) {
        val c = caidos(ctx)
        if (url !in c) return
        prefs(ctx).edit().putString("caidos", JSONArray((c - url).toList()).toString()).apply()
        guardarRespaldo(ctx)
    }
    fun fechaRevision(ctx: Context): String = prefs(ctx).getString("fechaRevision", "") ?: ""
    fun guardarRevision(ctx: Context, caidos: Set<String>) {
        prefs(ctx).edit()
            .putString("caidos", JSONArray(caidos.toList()).toString())
            .putString("fechaRevision", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date()))
            .apply()
        guardarRespaldo(ctx)
    }
    fun ocultarCaidos(ctx: Context) = prefs(ctx).getBoolean("ocultarCaidos", true)
    fun setOcultarCaidos(ctx: Context, v: Boolean) {
        prefs(ctx).edit().putBoolean("ocultarCaidos", v).apply()
        guardarRespaldo(ctx)
    }

    // ---------- Android Auto con imagen: modo pasajero ----------
    /** true = la imagen se ve también con el carro en marcha (decisión de Jorge: el video es para el pasajero). */
    fun modoPasajero(ctx: Context) = prefs(ctx).getBoolean("modoPasajero", true)
    fun setModoPasajero(ctx: Context, v: Boolean) {
        prefs(ctx).edit().putBoolean("modoPasajero", v).apply()
        guardarRespaldo(ctx)
    }

    /** Forma de mostrar la imagen en el carro: "A" ajustada (por defecto) o "B" directa. */
    fun formaImagen(ctx: Context) = prefs(ctx).getString("formaImagen", "A") ?: "A"
    fun setFormaImagen(ctx: Context, v: String) {
        prefs(ctx).edit().putString("formaImagen", v).apply()
        guardarRespaldo(ctx)
    }

    /** Cómo llena la imagen la pantalla del carro: "completa" (sin franjas, recorta bordes) o "entera". */
    fun ajusteImagen(ctx: Context) = prefs(ctx).getString("ajusteImagen", "completa") ?: "completa"
    fun setAjusteImagen(ctx: Context, v: String) {
        prefs(ctx).edit().putString("ajusteImagen", v).apply()
        guardarRespaldo(ctx)
    }

    /** Calidad máxima de la imagen en el carro: "auto" (720p), "alta" (1080p) o "ahorro" (480p). */
    fun calidad(ctx: Context) = prefs(ctx).getString("calidad", "auto") ?: "auto"
    fun setCalidad(ctx: Context, v: String) {
        prefs(ctx).edit().putString("calidad", v).apply()
        guardarRespaldo(ctx)
    }

    // ---------- apagado automático, botones grandes y megas gastados ----------
    /** Minutos sin tocar nada para apagarse sola (0 = nunca). */
    fun apagarMin(ctx: Context) = prefs(ctx).getInt("apagarMin", 0)
    fun setApagarMin(ctx: Context, v: Int) { prefs(ctx).edit().putInt("apagarMin", v).apply(); guardarRespaldo(ctx) }
    fun grandes(ctx: Context) = prefs(ctx).getBoolean("grandes", true)
    fun setGrandes(ctx: Context, v: Boolean) { prefs(ctx).edit().putBoolean("grandes", v).apply(); guardarRespaldo(ctx) }
    fun megas(ctx: Context): String = prefs(ctx).getString("megas", "{}") ?: "{}"
    @Synchronized fun sumarMegas(ctx: Context, n: Long, plan: Boolean) {
        if (n > 0) prefs(ctx).edit().putString("megas", Megas.anotar(megas(ctx), Megas.hoy(), n, plan)).apply()     // va en el próximo respaldo
    }

    // ---------- direcciones de repuesto de los favoritos (se vuelven a bajar solas: no hace falta respaldarlas) ----------
    private fun archivoRepuestos(ctx: Context) = File(ctx.filesDir, "repuestos.m3u")
    fun repuestos(ctx: Context): String = try { archivoRepuestos(ctx).takeIf { it.exists() }?.readText() ?: "" } catch (e: Exception) { "" }
    fun guardarRepuestos(ctx: Context, l: List<Canal>) {
        archivoRepuestos(ctx).writeText("#EXTM3U\n" + l.joinToString("\n") { c ->
            "#EXTINF:-1 group-title=\"${c.grupo}\",${c.nombre}\n" + (if (c.userAgent.isNotEmpty()) "#EXTVLCOPT:http-user-agent=${c.userAgent}\n" else "") +
                (if (c.referer.isNotEmpty()) "#EXTVLCOPT:http-referrer=${c.referer}\n" else "") + c.url
        })
    }
    fun revisionFavoritos(ctx: Context) = prefs(ctx).getLong("revisionFavoritos", 0L)
    /** Solo cambia la marca de los favoritos revisados; la de los demás canales queda igual. */
    fun guardarRevisionFavoritos(ctx: Context, revisados: Set<String>, muertos: Set<String>) {
        prefs(ctx).edit().putString("caidos", JSONArray(((caidos(ctx) - revisados) + muertos).toList()).toString())
            .putLong("revisionFavoritos", System.currentTimeMillis()).apply()
        guardarRespaldo(ctx)
    }

    // ---------- último canal ----------
    fun ultimo(ctx: Context): String = prefs(ctx).getString("ultimo", "") ?: ""
    fun guardarUltimo(ctx: Context, url: String) {
        prefs(ctx).edit().putString("ultimo", url).apply()
    }

    // ---------- respaldo ----------
    fun contenido(ctx: Context): String = JSONObject()
        .put("app", "TV JAT")
        .put("version", 1)
        .put("fecha", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date()))
        .put("nombreLista", nombreLista(ctx))
        .put("fuente", fuenteLista(ctx))
        .put("favoritos", JSONArray(favoritos(ctx).toList()))
        .put("recientes", JSONArray(prefs(ctx).getString("recientes", "[]") ?: "[]"))
        .put("ultimo", ultimo(ctx))
        .put("caidos", JSONArray(caidos(ctx).toList()))
        .put("fechaRevision", fechaRevision(ctx))
        .put("ocultarCaidos", ocultarCaidos(ctx))
        .put("modoPasajero", modoPasajero(ctx))
        .put("formaImagen", formaImagen(ctx))
        .put("ajusteImagen", ajusteImagen(ctx))
        .put("calidad", calidad(ctx))
        .put("apagarMin", apagarMin(ctx))
        .put("grandes", grandes(ctx))
        .put("megas", JSONObject(megas(ctx)))
        .put("progresoPeliculas", Peliculas.progresoJson(ctx))
        .put("listaM3u", textoLista(ctx) ?: "")
        .toString(2)

    fun exportar(ctx: Context, uri: Uri) {
        ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(contenido(ctx).toByteArray()) }
    }

    /** Recupera un respaldo. Devuelve cuántos canales trae la lista. */
    fun importar(ctx: Context, uri: Uri): Int {
        val texto = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: throw IllegalArgumentException("No se pudo leer el archivo")
        val json = JSONObject(texto)
        if (json.optString("app") != "TV JAT") throw IllegalArgumentException("Ese archivo no es un respaldo de JTV")
        val m3u = json.optString("listaM3u", "")
        if (m3u.isNotBlank()) File(ctx.filesDir, ARCHIVO_LISTA).writeText(m3u)
        val previos = favoritos(ctx)
        val fav = json.optJSONArray("favoritos") ?: JSONArray()
        for (i in 0 until fav.length()) previos.add(fav.optString(i))
        prefs(ctx).edit()
            .putString("nombreLista", json.optString("nombreLista", nombreLista(ctx)))
            .putString("fuente", json.optString("fuente", fuenteLista(ctx)))
            .putString("favoritos", JSONArray(previos.toList()).toString())
            .putString("recientes", (json.optJSONArray("recientes") ?: JSONArray()).toString())
            .putString("ultimo", json.optString("ultimo", ultimo(ctx)))
            .putString("caidos", (json.optJSONArray("caidos") ?: JSONArray()).toString())
            .putString("fechaRevision", json.optString("fechaRevision", ""))
            .putBoolean("ocultarCaidos", json.optBoolean("ocultarCaidos", true))
            .putBoolean("modoPasajero", json.optBoolean("modoPasajero", true))
            .putString("formaImagen", json.optString("formaImagen", "A"))
            .putString("ajusteImagen", json.optString("ajusteImagen", "completa"))
            .putString("calidad", json.optString("calidad", "auto"))
            .putInt("apagarMin", json.optInt("apagarMin", 0))
            .putBoolean("grandes", json.optBoolean("grandes", true))
            .putString("megas", (json.optJSONObject("megas") ?: JSONObject(megas(ctx))).toString())
            .apply()
        Peliculas.importar(ctx, json.optJSONObject("progresoPeliculas"))
        guardarRespaldo(ctx)
        return M3u.leer(m3u).size
    }

    /** Copia automática en Descargas/TVJAT (queda aunque se desinstale la app). */
    fun guardarRespaldo(ctx: Context) {
        if (Build.VERSION.SDK_INT < 29) return
        try {
            val datos = contenido(ctx).toByteArray()
            val guardada = prefs(ctx).getString("uriRespaldo", null)?.let { Uri.parse(it) }
            if (guardada != null) {
                try {
                    ctx.contentResolver.openOutputStream(guardada, "wt")?.use { it.write(datos) }
                    return
                } catch (e: Exception) { /* lo borraron: se crea otro */ }
            }
            val v = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, NOMBRE_RESPALDO)
                put(MediaStore.Downloads.MIME_TYPE, "application/json")
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/TVJAT")
            }
            val nueva = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return
            ctx.contentResolver.openOutputStream(nueva, "wt")?.use { it.write(datos) }
            prefs(ctx).edit().putString("uriRespaldo", nueva.toString()).apply()
        } catch (e: Exception) {
        }
    }
}
