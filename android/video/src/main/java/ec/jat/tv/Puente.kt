package ec.jat.tv

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import org.json.JSONObject

/**
 * JTV Video no guarda datos propios: todo (lista, favoritos, último canal, avance de películas,
 * opciones) vive en la app JTV, que ya hace el respaldo en Descargas/TVJAT. Esto lo pide y lo guarda allá.
 */
object Puente {
    private const val AUTORIDAD = "ec.jat.tv.datos"
    val LISTA: Uri = Uri.parse("content://$AUTORIDAD/lista")
    private val URI: Uri = Uri.parse("content://$AUTORIDAD")

    fun llamar(ctx: Context, metodo: String, arg: String? = null, extras: Bundle? = null): Bundle? = try {
        ctx.contentResolver.call(URI, metodo, arg, extras)
    } catch (e: Exception) { null }

    private var estadoCache: Bundle? = null
    private var estadoHora = 0L

    /** Estado de JTV (se guarda 1,5 s para no preguntar mil veces seguidas). */
    fun estado(ctx: Context): Bundle {
        val ahora = SystemClock.elapsedRealtime()
        val c = estadoCache
        if (c != null && ahora - estadoHora < 1500) return c
        val b = llamar(ctx, "estado") ?: return c ?: Bundle()     // JTV no contestó: vale lo último que se supo
        estadoCache = b; estadoHora = ahora
        return b
    }

    fun olvidar() { estadoHora = -10_000 }
    fun hayTvJat(ctx: Context) = llamar(ctx, "estado") != null
}

/** Mismos nombres que en JTV, pero los datos vienen por el Puente. */
object Datos {
    fun textoLista(ctx: Context): String? = try {
        ctx.contentResolver.openInputStream(Puente.LISTA)?.use { it.bufferedReader().readText() }
    } catch (e: Exception) { null }

    fun marcaLista(ctx: Context): Long = Puente.estado(ctx).getLong("marcaLista", 0L)
    fun favoritos(ctx: Context): Set<String> = Puente.estado(ctx).getStringArrayList("favoritos")?.toSet() ?: emptySet()
    fun caidos(ctx: Context): Set<String> = Puente.estado(ctx).getStringArrayList("caidos")?.toSet() ?: emptySet()
    fun quitarCaido(ctx: Context, url: String) { Puente.llamar(ctx, "quitarCaido", url); Puente.olvidar() }
    fun ultimo(ctx: Context): String = Puente.estado(ctx).getString("ultimo") ?: ""
    fun modoPasajero(ctx: Context) = Puente.estado(ctx).getBoolean("modoPasajero", true)
    fun formaImagen(ctx: Context): String = Puente.estado(ctx).getString("formaImagen") ?: "A"

    fun guardarUltimo(ctx: Context, url: String) { Puente.llamar(ctx, "guardarUltimo", url); Puente.olvidar() }
    fun setModoPasajero(ctx: Context, v: Boolean) { Puente.llamar(ctx, "modoPasajero", if (v) "1" else "0"); Puente.olvidar() }
    fun setFormaImagen(ctx: Context, v: String) { Puente.llamar(ctx, "formaImagen", v); Puente.olvidar() }
    fun ajusteImagen(ctx: Context): String = Puente.estado(ctx).getString("ajusteImagen") ?: "completa"
    fun setAjusteImagen(ctx: Context, v: String) { Puente.llamar(ctx, "ajusteImagen", v); Puente.olvidar() }
    /** Agrega o quita el canal de Favoritos (en JTV). Devuelve true si quedó como favorito. */
    fun cambiarFavorito(ctx: Context, url: String): Boolean {
        val b = Puente.llamar(ctx, "favorito", url)
        Puente.olvidar()
        return b?.getBoolean("es") ?: (url in favoritos(ctx))
    }
    fun apagarMin(ctx: Context) = Puente.estado(ctx).getInt("apagarMin", 0)
    fun setApagarMin(ctx: Context, v: Int) { Puente.llamar(ctx, "apagarMin", "$v"); Puente.olvidar() }
    fun grandes(ctx: Context) = Puente.estado(ctx).getBoolean("grandes", true)
    fun setGrandes(ctx: Context, v: Boolean) { Puente.llamar(ctx, "grandes", if (v) "1" else "0"); Puente.olvidar() }
    fun megas(ctx: Context): String = Puente.estado(ctx).getString("megas") ?: "{}"
    fun sumarMegas(ctx: Context, n: Long, plan: Boolean) {
        if (Puente.llamar(ctx, "megas", "$n", Bundle().apply { putBoolean("plan", plan) }) == null) Megas.devolver(n)
        Puente.olvidar()
    }
    fun repuestos(ctx: Context): String = Puente.llamar(ctx, "repuestos")?.getString("m3u") ?: ""
    fun calidad(ctx: Context): String = Puente.estado(ctx).getString("calidad") ?: "auto"
    fun setCalidad(ctx: Context, v: String) { Puente.llamar(ctx, "calidad", v); Puente.olvidar() }
    fun progreso(ctx: Context): JSONObject = try { JSONObject(Puente.estado(ctx).getString("progreso") ?: "{}") } catch (e: Exception) { JSONObject() }
}

object Reproduccion {
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
}

/** El diagnóstico se anota en JTV (⋮ → 🔧 Diagnóstico Android Auto). */
object Registro {
    private var instalado = false
    private var app: Context? = null
    fun anotar(ctx: Context, texto: String) { Puente.llamar(ctx, "anotar", texto) }
    fun instalar(ctx: Context) {
        if (instalado) return
        instalado = true
        app = ctx.applicationContext
        val previo = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { hilo, e ->
            val sw = java.io.StringWriter(); e.printStackTrace(java.io.PrintWriter(sw))
            app?.let { anotar(it, "❌ JTV VIDEO SE CERRÓ: " + sw.toString().lines().take(25).joinToString("\n    ")) }
            previo?.uncaughtException(hilo, e)
        }
    }
}

/** Pide a JTV que calle el modo radio si está sonando (para que no suenen los dos). */
object AutoService {
    var ctx: Context? = null
    fun pausarSiSuena() { ctx?.let { Puente.llamar(it, "pausarRadio") } }
}
