package ec.jat.tv

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.car.app.testing.TestCarContext
import androidx.media3.common.Player
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** Lo que falló en el carro (30 dic 2026): un solo canal para escoger, botones muertos y Apagar que no apagaba. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w800dp-h480dp-land-mdpi", application = android.app.Application::class)
class VideoCarroTest {

    /** Hace de JTV: entrega la lista, los favoritos y los canales caídos. */
    class JtvFalsa : ContentProvider() {
        companion object {
            var urls = listOf<String>(); var caidos = listOf<String>(); var ultimo = ""; var contesta = true; var nombres = listOf<String>(); var repuestos = ""; var apagarMin = 0; var megas = 0L
        }
        override fun onCreate() = true
        override fun call(m: String, arg: String?, x: Bundle?): Bundle? {
            if (!contesta) throw IllegalStateException("JTV dormida")
            if (m == "guardarUltimo") ultimo = arg.orEmpty()
            if (m == "apagarMin") apagarMin = arg!!.toInt()
            if (m == "megas") megas += arg!!.toLong()
            return Bundle().apply {
                putString("m3u", repuestos); putInt("apagarMin", apagarMin); putBoolean("grandes", true)
                putLong("marcaLista", 7L); putStringArrayList("favoritos", ArrayList(urls)); putStringArrayList("caidos", ArrayList(caidos))
                putBoolean("ocultarCaidos", true); putString("ultimo", ultimo); putBoolean("modoPasajero", true)
            }
        }
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            val f = File(context!!.cacheDir, "l.m3u")
            f.writeText("#EXTM3U\n" + urls.mapIndexed { i, u -> "#EXTINF:-1,${nombres.getOrNull(i) ?: "Canal $i"}\n$u" }.joinToString("\n"))
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        override fun getType(u: Uri) = null
        override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = null
        override fun insert(u: Uri, v: ContentValues?) = null
        override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    }

    private var tv: VideoCarro? = null
    private fun armar(n: Int, caidos: List<Int> = emptyList(), ultimo: Int = 0, nombres: List<String> = emptyList()): VideoCarro {
        JtvFalsa.urls = (0 until n).map { "file:///no-existe/canal$it.m3u8" }
        JtvFalsa.caidos = caidos.map { JtvFalsa.urls[it] }; JtvFalsa.ultimo = JtvFalsa.urls[ultimo]; JtvFalsa.contesta = true; JtvFalsa.repuestos = ""; JtvFalsa.apagarMin = 0; JtvFalsa.megas = 0
        JtvFalsa.nombres = nombres
        Robolectric.buildContentProvider(JtvFalsa::class.java).create("ec.jat.tv.datos")
        Puente.olvidar()
        val c = TestCarContext.createCarContext(RuntimeEnvironment.getApplication())
        AutoService.ctx = c
        return VideoCarro(c).also { tv = it }
    }
    @After fun fin() { tv?.liberar(); tv = null }

    private fun pasar(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun hastaQueFalle(t: VideoCarro) {
        repeat(300) { if (t.player.playerError != null) return; Thread.sleep(10); pasar(20) }
        fail("el canal roto no dio error: estado ${t.player.playbackState}, i=${t.player.currentMediaItemIndex}, " + t.diagnostico())
    }

    @Test fun losFavoritosCaidosNoSeEsconden() {
        val t = armar(5, caidos = listOf(0, 1, 3, 4), ultimo = 2)       // antes: solo quedaba 1 para escoger
        assertEquals(5, t.canales().size)
        println("PRUEBA favoritos en el carro con 4 de 5 marcados: ${t.canales().size}")
    }

    @Test fun losBotonesRevivenDespuesDeUnCanalCaido() {
        val t = armar(3); t.ponerCanales(t.canales(), 0)
        hastaQueFalle(t); assertEquals(Player.STATE_IDLE, t.player.playbackState)
        t.siguiente()
        assertEquals(1, t.player.currentMediaItemIndex)
        assertNotEquals(Player.STATE_IDLE, t.player.playbackState)       // antes se quedaba en IDLE: botón muerto
        t.anterior(); t.anterior(); assertEquals(2, t.player.currentMediaItemIndex)     // da la vuelta
        t.siguiente(); assertEquals(0, t.player.currentMediaItemIndex)
        println("PRUEBA botones después de un canal caído: OK")
    }

    @Test fun elCanalEscogidoNoSaltaAOtro() {
        val t = armar(4); t.ponerCanales(t.canales(), 1)
        hastaQueFalle(t); pasar(5000)
        assertEquals(1, t.player.currentMediaItemIndex)
        println("PRUEBA canal escogido caído: se queda en él")
    }

    @Test fun alAbrirSiBuscaUnoQueSirva() {
        val t = armar(4); t.empezar()
        hastaQueFalle(t); pasar(2000)
        assertTrue(t.player.currentMediaItemIndex > 0)
    }

    @Test fun apagarApagaDeVerdad() {
        val t = armar(4, ultimo = 2); t.empezar()
        hastaQueFalle(t)                                   // queda un salto pendiente a 1,5 s
        t.cerrar(); pasar(60_000)
        assertTrue(t.apagado); assertFalse(t.player.playWhenReady)
        assertEquals(0, t.player.mediaItemCount); assertEquals(Player.STATE_IDLE, t.player.playbackState)
        assertEquals(JtvFalsa.urls[2], JtvFalsa.ultimo)     // no se perdió el último canal
        t.onClick(10f, 10f)
        assertFalse(t.apagado); assertEquals(2, t.player.currentMediaItemIndex); assertTrue(t.player.playWhenReady)
        println("PRUEBA apagar: 1 minuto después sigue apagado, y al tocar prende en el mismo canal")
    }

    @Test fun apagarYBotones() {
        val t = armar(3); t.empezar(); t.cerrar(); t.siguiente()
        assertFalse(t.apagado); assertTrue(t.player.mediaItemCount > 0)
    }

    @Test fun unSoloFavorito() {
        val t = armar(1); t.empezar(); t.siguiente(); t.anterior()
        assertEquals(0, t.player.currentMediaItemIndex)
    }

    @Test fun siJtvNoContestaNoSePierdeLaLista() {
        val t = armar(5); assertEquals(5, t.canales().size)
        JtvFalsa.contesta = false; Puente.olvidar()
        assertEquals(5, t.canales().size)
    }

    // ---------------------------------------------------------------- las 6 ideas del 30 dic
    @Test fun repuestoEncuentraElMismoCanalYNoOtro() {
        val l = listOf("Ecuavisa (1080p) [Geo-blocked]", "Ecuavisa Internacional", "ECUAVISA HD", "Teleamazonas", "Canal 5", "Canal 5").mapIndexed { i, n -> Canal(n, "u$i") }
        assertEquals("u2", Repuesto.buscar(l, l[0], emptySet(), emptySet())?.url)
        assertNull(Repuesto.buscar(l, l[0], setOf("u2"), emptySet()))
        assertNull(Repuesto.buscar(l, l[3], emptySet(), emptySet())); assertNull(Repuesto.buscar(l, l[4], emptySet(), emptySet()))
        assertEquals(Repuesto.clave("Telerama"), Repuesto.clave("Telérama (720p)"))
    }

    @Test fun siEcuavisaCaePruebaOtraDireccion() {
        val t = armar(2, nombres = listOf("Ecuavisa", "Teleamazonas"))
        JtvFalsa.repuestos = "#EXTM3U\n#EXTINF:-1,Ecuavisa (720p)\nfile:///no-existe/otra1.m3u8\n#EXTINF:-1,Ecuavisa HD\nfile:///no-existe/otra2.m3u8\n#EXTINF:-1,Gamavision\nfile:///no-existe/gama.m3u8"
        t.ponerCanales(t.canales(), 0)
        val vistas = LinkedHashSet<String>()
        repeat(500) { t.player.currentMediaItem?.localConfiguration?.uri?.let { vistas.add(it.toString().substringAfterLast('/')) }; Thread.sleep(5); pasar(20) }
        assertEquals(listOf("canal0.m3u8", "otra1.m3u8", "otra2.m3u8"), vistas.toList())     // prueba las dos y no se va a otro canal ni da vueltas
        assertEquals(0, t.player.currentMediaItemIndex); assertEquals(JtvFalsa.urls[0], t.player.currentMediaItem!!.mediaId); assertEquals(JtvFalsa.urls[0], JtvFalsa.ultimo)
        println("PRUEBA repuesto: probó $vistas")
        t.siguiente(); assertEquals(1, t.player.currentMediaItemIndex)
    }

    @Test fun calidadBajaConDosPausasEnDosMinutos() {
        val c = CalidadAuto()
        assertFalse(c.pausa(0, 1080)); assertFalse(c.pausa(200_000, 1080)); assertTrue(c.pausa(250_000, 1080)); assertEquals(720, c.alto(1080))
        assertFalse(c.pausa(251_000, 1080)); assertTrue(c.pausa(252_000, 1080)); assertEquals(480, c.alto(1080))
        repeat(9) { assertFalse(c.pausa(253_000L + it, 1080)) }; assertEquals(480, c.alto(1080)); assertEquals(480, c.alto(480))
        c.olvidar(); assertEquals(1080, c.alto(1080))
    }

    @Test fun seApagaSolaSiNadieToca() {
        val t = armar(2); t.arrancar(); t.empezar(); JtvFalsa.apagarMin = 30; Puente.olvidar()
        pasar(28 * 60_000L); assertFalse(t.apagado)
        t.pausaSigue(); t.pausaSigue(); pasar(28 * 60_000L); assertFalse(t.apagado)          // tocar algo vuelve a contar
        pasar(3 * 60_000L); assertTrue(t.apagado)
        t.prender(); pasar(20 * 60_000L); assertFalse(t.apagado)
        JtvFalsa.apagarMin = 0; Puente.olvidar(); pasar(5 * 3600_000L); assertFalse(t.apagado)
        println("PRUEBA apagado automático: OK")
    }

    @Test fun megasPorDiaYMes() {
        var j = "{}"
        j = Megas.anotar(j, "2026-12-29", 5_000_000, true); j = Megas.anotar(j, "2026-12-30", 7_000_000, true); j = Megas.anotar(j, "2026-12-30", 3_000_000, true)
        j = Megas.anotar(j, "2026-12-30", 9_000_000, false); j = Megas.anotar(j, "2026-11-30", 1_000_000, true)
        assertArrayEquals(longArrayOf(10_000_000, 9_000_000, 15_000_000, 9_000_000), Megas.resumen(j, "2026-12-30"))
        for (k in 1..90) j = Megas.anotar(j, "2027-%02d-%02d".format(1 + k / 28, 1 + k % 28), 1, true)
        assertEquals(62, org.json.JSONObject(j).length()); Megas.resumen("roto", "x")
        assertEquals("1.5 GB", Megas.texto(1_500_000_000)); assertEquals("35 MB", Megas.texto(35_400_000))
        val t = armar(1); Megas.sacar(); Megas.sumar(123); t.cerrar(); assertEquals(123, JtvFalsa.megas)
    }

    /** Dibuja la pantalla del carro para mirarla. */
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun dibujo() {
        for ((an, al) in listOf(800 to 480, 1280 to 720)) for (conLista in listOf(false, true)) {
            val t = armar(6, caidos = listOf(2), nombres = listOf("Ecuavisa", "Teleamazonas", "TC Televisión", "Gamavisión", "Telerama", "Ecuador TV"))
            fun campo(n: String, v: Any) = VideoCarro::class.java.getDeclaredField(n).apply { isAccessible = true }.set(t, v)
            campo("ancho", an); campo("alto", al)
            val v = VideoCarro::class.java.getDeclaredMethod("armarVista", android.content.Context::class.java).apply { isAccessible = true }
                .invoke(t, android.view.ContextThemeWrapper(RuntimeEnvironment.getApplication(), ec.jat.tv.video.R.style.Jtv_Pantalla)) as android.view.View
            t.ponerCanales(t.canales(), 0); t.mostrarPanel(); if (conLista) t.pintarPanel()
            pasar(300)
            v.measure(android.view.View.MeasureSpec.makeMeasureSpec(an, 1 shl 30), android.view.View.MeasureSpec.makeMeasureSpec(al, 1 shl 30)); v.layout(0, 0, an, al)
            val b = android.graphics.Bitmap.createBitmap(an, al, android.graphics.Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(b))
            File("build/dibujos").apply { mkdirs() }.resolve("carro_${an}_${if (conLista) "lista" else "botones"}.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            t.liberar(); tv = null
        }
    }
}
