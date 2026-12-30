package ec.jat.tv

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.text.Normalizer
import java.util.concurrent.atomic.AtomicLong

// Este archivo es IGUAL en la app del celular (app) y en la del carro (video).

/** Dirección de repuesto: el mismo canal (mismo nombre) en otra dirección. */
object Repuesto {
    private val SOBRA = Regex("\\(.*?\\)|\\[.*?]|\\b(hd|fhd|uhd|sd|4k|\\d{3,4}p|ecuador|ec)\\b")
    private val GENERICO = Regex("(canal|tv|teve|tele)*\\d*")
    fun clave(nombre: String): String = Normalizer.normalize(nombre.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "").replace(SOBRA, " ").replace(Regex("[^a-z0-9ñ]+"), "")

    /** Otra dirección del mismo canal que no se haya probado; primero las que no están marcadas como caídas. */
    fun buscar(todos: List<Canal>, roto: Canal, probadas: Set<String>, caidos: Set<String>): Canal? {
        val k = clave(roto.nombre)
        if (k.length < 3 || GENERICO.matches(k)) return null          // "Canal 5" hay en muchos países: podría ser otro
        return todos.filter { it.url != roto.url && it.url !in probadas && clave(it.nombre) == k }.minByOrNull { if (it.url in caidos) 1 else 0 }
    }
}

/** Calidad automática: con 2 pausas por internet lento en 2 minutos baja un escalón. No cambia la calidad guardada. */
class CalidadAuto {
    var escalones = 0; private set
    private val pausas = ArrayDeque<Long>()
    /** Devuelve true si hay que bajar la calidad ahora. */
    fun pausa(ahora: Long, base: Int): Boolean {
        while (pausas.isNotEmpty() && ahora - pausas.first() > 120_000) pausas.removeFirst()
        pausas.addLast(ahora)
        if (pausas.size < 2 || alto(base) <= 480) return false
        pausas.clear(); escalones++
        return true
    }
    /** Alto de imagen que toca, partiendo del elegido (1080, 720 o 480). */
    fun alto(base: Int): Int { val l = listOf(1080, 720, 480); return l[(l.indexOf(base).coerceAtLeast(0) + escalones).coerceAtMost(2)] }
    fun olvidar() { escalones = 0; pausas.clear() }
}

/** Apagado automático: se apaga después de N minutos SIN TOCAR nada; un minuto antes avisa. */
class Dormir(private val minutos: () -> Int) {
    enum class Que { NADA, AVISAR, APAGAR }
    private var toque = 0L
    private var avisado = false
    /** Devuelve true si el toque quitó el aviso de "se apaga en 1 minuto". */
    fun tocar(ahora: Long): Boolean { toque = ahora; val a = avisado; avisado = false; return a }
    fun paso(ahora: Long): Que {
        val m = minutos()
        if (m <= 0) { toque = ahora; avisado = false; return Que.NADA }
        val va = ahora - toque
        if (va >= m * 60_000L) { toque = ahora; avisado = false; return Que.APAGAR }
        if (!avisado && va >= (m - 1) * 60_000L) { avisado = true; return Que.AVISAR }
        return Que.NADA
    }
}

/** Cuenta lo que se baja de internet de verdad (lo que el grabador entrega dentro del celular no cuenta). */
@androidx.annotation.OptIn(UnstableApi::class)
object Megas : TransferListener {
    private val sinGuardar = AtomicLong()
    private val sesion = AtomicLong()
    fun sumar(n: Long) { if (n > 0) { sinGuardar.addAndGet(n); sesion.addAndGet(n) } }
    fun deEstaVez() = sesion.get()
    /** Lo contado desde la última vez que se guardó. */
    fun sacar(): Long = sinGuardar.getAndSet(0)
    /** No se pudo guardar: queda para la próxima. */
    fun devolver(n: Long) { sinGuardar.addAndGet(n) }
    private fun local(u: Uri) = u.host == "127.0.0.1"
    override fun onTransferInitializing(s: DataSource, d: DataSpec, red: Boolean) {}
    override fun onTransferStart(s: DataSource, d: DataSpec, red: Boolean) {}
    override fun onBytesTransferred(s: DataSource, d: DataSpec, red: Boolean, n: Int) { if (red && !local(d.uri)) sumar(n.toLong()) }
    override fun onTransferEnd(s: DataSource, d: DataSpec, red: Boolean) {}

    fun texto(b: Long) = if (b >= 1_000_000_000) String.format(java.util.Locale.US, "%.1f GB", b / 1e9) else "${b / 1_000_000} MB"

    /** Suma al día de hoy {"2026-12-30":[plan, wifi]} y guarda solo los últimos 62 días. */
    fun anotar(json: String, dia: String, bytes: Long, plan: Boolean): String {
        val o = try { org.json.JSONObject(json) } catch (e: Exception) { org.json.JSONObject() }
        val a = o.optJSONArray(dia)
        val p = (a?.optLong(0) ?: 0L) + if (plan) bytes else 0L
        val w = (a?.optLong(1) ?: 0L) + if (plan) 0L else bytes
        o.put(dia, org.json.JSONArray().put(p).put(w))
        o.keys().asSequence().toList().sorted().dropLast(62).forEach { o.remove(it) }
        return o.toString()
    }
    /** (hoy del plan, hoy WiFi, mes del plan, mes WiFi) */
    fun resumen(json: String, dia: String): LongArray {
        val o = try { org.json.JSONObject(json) } catch (e: Exception) { org.json.JSONObject() }
        val r = LongArray(4)
        o.keys().forEach { k -> val a = o.optJSONArray(k) ?: return@forEach
            if (k == dia) { r[0] = a.optLong(0); r[1] = a.optLong(1) }
            if (k.take(7) == dia.take(7)) { r[2] += a.optLong(0); r[3] += a.optLong(1) } }
        return r
    }
    fun hoy(): String = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
}
