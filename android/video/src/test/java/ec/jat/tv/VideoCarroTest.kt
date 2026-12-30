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
@Config(sdk = [33], application = android.app.Application::class)
class VideoCarroTest {

    /** Hace de JTV: entrega la lista, los favoritos y los canales caídos. */
    class JtvFalsa : ContentProvider() {
        companion object {
            var urls = listOf<String>(); var caidos = listOf<String>(); var ultimo = ""; var contesta = true
        }
        override fun onCreate() = true
        override fun call(m: String, arg: String?, x: Bundle?): Bundle? {
            if (!contesta) throw IllegalStateException("JTV dormida")
            if (m == "guardarUltimo") ultimo = arg.orEmpty()
            return Bundle().apply {
                putLong("marcaLista", 7L); putStringArrayList("favoritos", ArrayList(urls)); putStringArrayList("caidos", ArrayList(caidos))
                putBoolean("ocultarCaidos", true); putString("ultimo", ultimo); putBoolean("modoPasajero", true)
            }
        }
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            val f = File(context!!.cacheDir, "l.m3u")
            f.writeText("#EXTM3U\n" + urls.mapIndexed { i, u -> "#EXTINF:-1,Canal $i\n$u" }.joinToString("\n"))
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        override fun getType(u: Uri) = null
        override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = null
        override fun insert(u: Uri, v: ContentValues?) = null
        override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    }

    private var tv: VideoCarro? = null
    private fun armar(n: Int, caidos: List<Int> = emptyList(), ultimo: Int = 0): VideoCarro {
        JtvFalsa.urls = (0 until n).map { "file:///no-existe/canal$it.m3u8" }
        JtvFalsa.caidos = caidos.map { JtvFalsa.urls[it] }; JtvFalsa.ultimo = JtvFalsa.urls[ultimo]; JtvFalsa.contesta = true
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
        println("PRUEBA lista=" + M3u.leer(Datos.textoLista(t.ctx)!!).map { it.url } + " fav=" + Datos.favoritos(t.ctx))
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
}
