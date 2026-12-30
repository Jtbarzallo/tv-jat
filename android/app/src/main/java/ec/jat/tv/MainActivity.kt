package ec.jat.tv

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

class MainActivity : Activity() {

    companion object {
        private const val PEDIR_LISTA = 1
        private const val PEDIR_EXPORTAR = 2
        private const val PEDIR_IMPORTAR = 3
        private const val PEDIR_PERMISO_INSTALAR = 10
        private const val PEDIR_DESINSTALAR = 11
        private const val PEDIR_INSTALAR = 12
        private const val PEDIR_ACTUALIZAR = 13
        private var avisoCarroMostrado = false
        private const val TODOS = "Todos los canales"
        private const val FAVORITOS = "★ Favoritos"
    }

    private var canales: List<Canal> = emptyList()
    private var filtrados: List<Canal> = emptyList()
    private var favoritos: MutableSet<String> = mutableSetOf()
    private var caidos: Set<String> = emptySet()
    private var revisando = false
    private var grupos: List<String> = listOf(TODOS, FAVORITOS)

    private lateinit var titulo: TextView
    private lateinit var estado: TextView
    private lateinit var buscar: EditText
    private lateinit var filaChips: LinearLayout
    private lateinit var scrollChips: android.widget.HorizontalScrollView
    private var grupoSel = 0              // posición en "grupos" (0 = todos)
    private lateinit var lista: ListView
    private lateinit var heroNombre: TextView
    private lateinit var heroEtiqueta: TextView
    private lateinit var heroBoton: TextView
    private val adaptador = Adaptador()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Registro.instalar(this)
        window.statusBarColor = Jtv.NEGRO
        window.navigationBarColor = Jtv.FONDO
        construirPantalla()
        favoritos = Datos.favoritos(this)
        caidos = Datos.caidos(this)

        if (!atenderIntent(intent)) {
            val texto = Datos.textoLista(this)
            if (texto != null) {
                mostrarLista(texto)
                if (Datos.fechaRevision(this).isEmpty()) revisarCanales()
            }
            else descargarLista(Datos.LISTA_ECUADOR, "Canales de Ecuador")
        }
        revisarVideoCarro()
        lista.postDelayed({ if (!isFinishing) revisarFavoritos(false) }, 8000)
    }

    // ---------------- favoritos listos antes de salir ----------------
    private var revisandoFav = false

    /** Hay WiFi sin límite de datos (la revisión sola nunca gasta el plan). */
    private fun hayWifi(): Boolean = try {
        val cm = getSystemService(android.net.ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.let {
            it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) && it.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED) &&
                it.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } == true
    } catch (e: Exception) { false }

    /**
     * Prueba los favoritos y busca repuesto para los que fallan. Sola: con WiFi, como mucho cada 12 horas, y solo avisa si algo falla.
     * A mano (⋮ → Revisar mis favoritos): cuando se pida, y siempre dice el resultado.
     */
    private fun revisarFavoritos(aMano: Boolean) {
        if (revisandoFav || revisando) { if (aMano) aviso("Ya estoy revisando, espera un momento"); return }
        val f = Datos.favoritos(this)
        val favs = canales.filter { it.url in f }
        if (favs.isEmpty()) { if (aMano) aviso("Aún no tienes favoritos. Toca ☆ junto a un canal."); return }
        if (!aMano && (!hayWifi() || System.currentTimeMillis() - Datos.revisionFavoritos(this) < 12 * 3600_000L)) return
        revisandoFav = true
        if (aMano) aviso("🩺 Probando tus ${favs.size} favoritos…")
        val propios = canales
        thread {
            val otros = listOf(Datos.LISTA_ECUADOR, "https://raw.githubusercontent.com/iptv-org/iptv/master/streams/ec.m3u")
                .flatMap { try { M3u.leer(M3u.descargar(it)) } catch (e: Exception) { emptyList() } }
            val (muertos, rep) = try { Revisar.favoritos(favs, propios + otros) } catch (e: Exception) { favs.map { it.url }.toSet() to emptyMap() }
            val sinInternet = muertos.size >= favs.size && rep.isEmpty() && otros.isEmpty()
            if (!sinInternet) {
                Datos.guardarRevisionFavoritos(this, favs.map { it.url }.toSet(), muertos)
                // primero los repuestos ya probados; después los demás con el mismo nombre
                val claves = favs.map { Repuesto.clave(it.nombre) }.toSet()
                val guardar = rep.values + otros.filter { Repuesto.clave(it.nombre) in claves && it.url !in f }
                if (otros.isNotEmpty() || rep.isNotEmpty()) Datos.guardarRepuestos(this, guardar.distinctBy { it.url })
            }
            runOnUiThread {
                revisandoFav = false
                if (isFinishing) return@runOnUiThread
                if (sinInternet) { if (aMano) aviso("No se pudo revisar: parece que no hay internet"); return@runOnUiThread }
                caidos = Datos.caidos(this); filtrar()
                if (muertos.isEmpty()) { if (aMano) aviso("✔ Tus ${favs.size} favoritos funcionan"); return@runOnUiThread }
                val malos = favs.filter { it.url in muertos }
                AlertDialog.Builder(this).setTitle("🩺 Favoritos que hoy no responden")
                    .setMessage(malos.joinToString("\n") { "✖ ${it.nombre}" + if (it.url in rep) "  →  🔁 tiene otra señal que sí funciona" else "" } +
                        "\n\nFuncionan ${favs.size - malos.size} de ${favs.size}." +
                        (if (rep.isNotEmpty()) "\nLos que tienen otra señal se ven igual: la app cambia sola." else ""))
                    .setPositiveButton("Entendido", null).show()
            }
        }
    }

    /** Cuánto internet ha gastado la TV. */
    private fun verMegas() {
        val g = Megas.resumen(Datos.megas(this), Megas.hoy())
        AlertDialog.Builder(this).setTitle("📊 Internet que gasta la TV")
            .setMessage("De tu plan de datos\n   Hoy: ${Megas.texto(g[0])}\n   Este mes: ${Megas.texto(g[2])}\n\nPor WiFi (no gasta tu plan)\n   Hoy: ${Megas.texto(g[1])}\n   Este mes: ${Megas.texto(g[3])}\n\nCuenta los canales vistos en JTV y en el carro desde esta versión. No cuenta TikTok ni YouTube.")
            .setPositiveButton("Entendido", null).show()
    }

    // ---------------- apps del carro (JTV Video y JTV YouTube) ----------------
    /** App del carro que se está instalando (para saber de cuál es la respuesta del instalador). */
    private var appEnCurso: AppCarro = InstaladorVideo.VIDEO

    /** Si una app del carro está instalada pero Android Auto la esconde, ofrece arreglarlo. */
    private fun revisarVideoCarro() {
        if (avisoCarroMostrado) return
        val ap = InstaladorVideo.TODAS.firstOrNull { val e = it.estado(this); e.instalada && !e.lista } ?: return
        avisoCarroMostrado = true
        AlertDialog.Builder(this)
            .setTitle("🚗 ${ap.nombre} no sale en el carro")
            .setMessage("Android Auto la esconde porque fue instalada desde Chrome y no desde Google Play.\n\n" +
                "JTV la puede reinstalar de la forma correcta. Solo toca los botones que vayan saliendo.")
            .setPositiveButton("Arreglar ahora") { _, _ -> instalarApp(ap) }
            .setNegativeButton("Después", null)
            .show()
    }

    private fun instalarApp(ap: AppCarro) {
        appEnCurso = ap
        if (android.os.Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(this)
                .setTitle("Paso 1: dar permiso")
                .setMessage("En la pantalla que se abre, activa \"Permitir desde esta fuente\" para JTV y luego regresa con la flecha ←.")
                .setPositiveButton("Abrir") { _, _ ->
                    startActivityForResult(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")), PEDIR_PERMISO_INSTALAR)
                }
                .setNegativeButton("Cancelar", null)
                .show()
            return
        }
        val e = ap.estado(this)
        if (e.instalada && !e.lista) {
            AlertDialog.Builder(this)
                .setTitle("Paso 2: quitar la versión de Chrome")
                .setMessage("Primero hay que quitar la ${ap.nombre} que instalaste desde Chrome. " +
                    "En la pantalla que se abre toca \"Aceptar\" o \"Desinstalar\".\n\nTus canales, favoritos y películas NO se borran (están en JTV).")
                .setPositiveButton("Continuar") { _, _ ->
                    @Suppress("DEPRECATION")
                    startActivityForResult(Intent(Intent.ACTION_UNINSTALL_PACKAGE,
                        Uri.parse("package:${ap.paquete}")).putExtra(Intent.EXTRA_RETURN_RESULT, true),
                        PEDIR_DESINSTALAR)
                }
                .setNegativeButton("Cancelar", null)
                .show()
            return
        }
        descargarEInstalar(ap)
    }

    private fun descargarEInstalar(ap: AppCarro) {
        appEnCurso = ap
        val texto = TextView(this).apply { textSize = 18f; setPadding(50, 40, 50, 40); text = "Descargando ${ap.nombre}… 0 %" }
        val dlg = AlertDialog.Builder(this).setTitle("Paso 3: descargar").setView(texto).setCancelable(false).show()
        thread {
            try {
                ap.descargar(this) { p -> runOnUiThread { texto.text = "Descargando ${ap.nombre}… $p %" } }
                runOnUiThread { dlg.dismiss(); lanzarInstalador(ap) }
            } catch (ex: Exception) {
                runOnUiThread {
                    dlg.dismiss()
                    AlertDialog.Builder(this).setTitle("No se pudo descargar")
                        .setMessage("Revisa que tengas internet y vuelve a intentar.\n\n(${ex.message})")
                        .setPositiveButton("Reintentar") { _, _ -> descargarEInstalar(ap) }
                        .setNegativeButton("Cerrar", null).show()
                }
            }
        }
    }

    private fun lanzarInstalador(ap: AppCarro) {
        val uri = ap.uriApk
        @Suppress("DEPRECATION")
        val base = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            putExtra(Intent.EXTRA_INSTALLER_PACKAGE_NAME, InstaladorVideo.PLAY)
            putExtra("installerPackageName", InstaladorVideo.PLAY)
            putExtra("android.intent.extra.INSTALL_REASON", 1)
            putExtra(Intent.EXTRA_RETURN_RESULT, true)
        }
        Registro.anotar(this, "Instalar ${ap.nombre}: lanzando instalador")
        // Primero el instalador de Google directo (el de Xiaomi a veces no pasa el dato de "Google Play")
        for (p in listOf("com.google.android.packageinstaller", "com.android.packageinstaller")) {
            val i = Intent(base).setPackage(p)
            if (i.resolveActivity(packageManager) != null) {
                try {
                    grantUriPermission(p, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    startActivityForResult(i, PEDIR_INSTALAR)
                    return
                } catch (ex: Exception) {
                    Registro.anotar(this, "Instalador $p falló: ${ex.message}")
                }
            }
        }
        startActivityForResult(base, PEDIR_INSTALAR)
    }

    private fun resultadoApp(ap: AppCarro) {
        val e = ap.estado(this)
        Registro.anotar(this, ap.resumen(this))
        val b = AlertDialog.Builder(this)
        when {
            e.lista -> b.setTitle("✅ Listo")
                .setMessage("${ap.nombre} quedó instalada como de Google Play. Ahora Android Auto sí la muestra.\n\n" +
                    "1. Desconecta el celular del carro.\n2. Vuelve a conectarlo.\n3. Toca los cuadritos ▦ y busca el ícono de \"${ap.nombre}\".")
                .setPositiveButton("OK", null)
            !e.instalada -> b.setTitle("No se terminó de instalar")
                .setMessage("La instalación se canceló. Vuelve a intentar y toca \"Instalar\" cuando lo pida.")
                .setPositiveButton("Reintentar") { _, _ -> instalarApp(ap) }
                .setNegativeButton("Cerrar", null)
            else -> b.setTitle("⚠️ Se instaló, pero el celular no la marcó como de Google Play")
                .setMessage(ap.resumen(this) + "\n\nToca \"Compartir\" y mándale este mensaje a Claude.")
                .setPositiveButton("Compartir") { _, _ ->
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"; putExtra(Intent.EXTRA_TEXT, "JTV " +
                            packageManager.getPackageInfo(packageName, 0).versionName + " / Android " +
                            android.os.Build.VERSION.RELEASE + " / " + android.os.Build.MANUFACTURER + " " +
                            android.os.Build.MODEL + "\n" + ap.resumen(this@MainActivity) + "\n\n" + Registro.leer(this@MainActivity))
                    }, "Compartir"))
                }
                .setNegativeButton("Cerrar", null)
        }
        b.show()
    }

    // ---------------- 🔄 actualizar todo desde GitHub con un botón ----------------
    private var actualizando = false
    private val colaActualizar = ArrayDeque<AppCarro>()
    private var numeroNuevo = -1

    /** Botón 🔄: busca la última versión en GitHub y, si hay una nueva, actualiza JTV, JTV Video y JTV YouTube. */
    private fun buscarActualizacion() {
        val texto = TextView(this).apply { textSize = 18f; setPadding(50, 40, 50, 40); text = "Buscando la última versión…" }
        val dlg = AlertDialog.Builder(this).setTitle("🔄 Actualizar").setView(texto).setCancelable(true).show()
        thread {
            try {
                val ultimo = InstaladorVideo.numeroUltimo()
                val mio = InstaladorVideo.numeroInstalado(this, packageName)
                // las apps del carro que estén instaladas y viejas
                val viejas = InstaladorVideo.TODAS.filter {
                    val n = InstaladorVideo.numeroInstalado(this, it.paquete); n in 0 until ultimo
                }
                runOnUiThread {
                    dlg.dismiss()
                    if (ultimo <= mio && viejas.isEmpty()) {
                        AlertDialog.Builder(this).setTitle("✅ Ya tienes la última versión")
                            .setMessage("JTV 1.0.$mio está al día." +
                                InstaladorVideo.TODAS.filter { InstaladorVideo.numeroInstalado(this, it.paquete) >= 0 }
                                    .joinToString("") { "\n${it.nombre} también." })
                            .setPositiveButton("OK", null).show()
                        return@runOnUiThread
                    }
                    val lista = viejas.map { "• ${it.nombre}" } + (if (ultimo > mio) listOf("• JTV (esta app, va al final)") else emptyList())
                    AlertDialog.Builder(this).setTitle("🆕 Hay una versión nueva: 1.0.$ultimo")
                        .setMessage("Tienes la 1.0.$mio. Se va a actualizar:\n" + lista.joinToString("\n") +
                            "\n\nSolo toca \"Actualizar\" o \"Instalar\" en cada ventana que salga. " +
                            "Tus canales, favoritos y películas no se borran.")
                        .setPositiveButton("Actualizar") { _, _ ->
                            numeroNuevo = ultimo
                            colaActualizar.clear(); colaActualizar.addAll(viejas)
                            if (ultimo > mio) colaActualizar.addLast(InstaladorVideo.PROPIA)
                            actualizando = true
                            Registro.anotar(this, "🔄 Actualizar a 1.0.$ultimo: " + colaActualizar.joinToString { it.nombre })
                            siguienteActualizacion()
                        }
                        .setNegativeButton("Después", null).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    dlg.dismiss()
                    AlertDialog.Builder(this).setTitle("No se pudo revisar")
                        .setMessage("Revisa que tengas internet y vuelve a intentar.\n\n(${e.message})")
                        .setPositiveButton("Reintentar") { _, _ -> buscarActualizacion() }
                        .setNegativeButton("Cerrar", null).show()
                }
            }
        }
    }

    /** Instala la siguiente app de la cola (las del carro primero, JTV al final). */
    private fun siguienteActualizacion() {
        if (android.os.Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(this)
                .setTitle("Falta un permiso")
                .setMessage("En la pantalla que se abre, activa \"Permitir desde esta fuente\" para JTV y luego regresa con la flecha ←.")
                .setPositiveButton("Abrir") { _, _ ->
                    startActivityForResult(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")), PEDIR_PERMISO_INSTALAR)
                }
                .setNegativeButton("Cancelar") { _, _ -> actualizando = false }
                .show()
            return
        }
        val ap = colaActualizar.removeFirstOrNull()
        if (ap == null) {
            actualizando = false
            AlertDialog.Builder(this).setTitle("✅ Listo")
                .setMessage("Todo quedó actualizado a la versión 1.0.$numeroNuevo.\n\nSi estás conectado al carro, desconecta y vuelve a conectar el celular.")
                .setPositiveButton("OK", null).show()
            return
        }
        appEnCurso = ap
        val texto = TextView(this).apply { textSize = 18f; setPadding(50, 40, 50, 40); text = "Descargando ${ap.nombre}… 0 %" }
        val dlg = AlertDialog.Builder(this).setTitle("🔄 Actualizando").setView(texto).setCancelable(false).show()
        thread {
            try {
                ap.descargar(this) { p -> runOnUiThread { texto.text = "Descargando ${ap.nombre}… $p %" } }
                runOnUiThread {
                    dlg.dismiss()
                    if (ap === InstaladorVideo.PROPIA) instalarEstaApp() else lanzarInstalador(ap)
                }
            } catch (ex: Exception) {
                runOnUiThread {
                    dlg.dismiss()
                    actualizando = false
                    AlertDialog.Builder(this).setTitle("No se pudo descargar ${ap.nombre}")
                        .setMessage("Revisa que tengas internet y vuelve a intentar con 🔄.\n\n(${ex.message})")
                        .setPositiveButton("OK", null).show()
                }
            }
        }
    }

    /** Actualiza la propia JTV (al terminar, JTV se cierra; ábrela otra vez). */
    private fun instalarEstaApp() {
        val uri = InstaladorVideo.PROPIA.uriApk
        Registro.anotar(this, "🔄 Instalando JTV 1.0.$numeroNuevo")
        @Suppress("DEPRECATION")
        val i = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            putExtra(Intent.EXTRA_RETURN_RESULT, true)
        }
        AlertDialog.Builder(this).setTitle("Último paso: JTV")
            .setMessage("Ahora se actualiza esta app. Al terminar JTV se cierra: ábrela otra vez y ya está.")
            .setPositiveButton("Continuar") { _, _ ->
                try { startActivityForResult(i, PEDIR_ACTUALIZAR) } catch (e: Exception) {
                    actualizando = false; aviso("No se pudo abrir el instalador: ${e.message}")
                }
            }
            .setCancelable(false).show()
    }

    /** Menú: poner una app del carro (o reinstalarla para actualizarla). */
    private fun ponerAppCarro(ap: AppCarro) {
        val e = ap.estado(this)
        if (e.lista) AlertDialog.Builder(this).setTitle("🚗 ${ap.nombre}")
            .setMessage("Ya está bien instalada (como de Google Play). Debe salir en el carro con su ícono.\n\n" +
                "¿Quieres reinstalarla igual (por ejemplo, para actualizarla)?")
            .setPositiveButton("Reinstalar") { _, _ -> descargarEInstalar(ap) }
            .setNegativeButton("No", null).show()
        else instalarApp(ap)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        atenderIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        favoritos = Datos.favoritos(this)
        adaptador.notifyDataSetChanged()
        pintarHero()
    }

    // ---------------- pantalla (diseño JTV) ----------------
    private fun construirPantalla() {
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Jtv.Fondo()
            setPadding(dp(16), dp(14), dp(16), 0)
        }

        // ---- barra de arriba: logo oficial + acciones
        val cabecera = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        cabecera.addView(Jtv.logo(this, 30), LinearLayout.LayoutParams(-2, dp(30)))
        cabecera.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val btnPelis = Jtv.botonIcono(this, "🎬") { startActivity(Intent(this, PeliculasActivity::class.java)) }
        cabecera.addView(btnPelis, LinearLayout.LayoutParams(dp(44), dp(44)))
        val btnListas = Jtv.botonSecundario(this, "Listas ▾") {}.apply {
            setPadding(dp(14), 0, dp(14), 0); Jtv.sp(this, 14f)
        }
        btnListas.setOnClickListener { menuListas(it) }
        cabecera.addView(btnListas, LinearLayout.LayoutParams(-2, dp(44)).apply { marginStart = dp(8) })
        val btnAct = Jtv.botonIcono(this, "🔄") { buscarActualizacion() }
        cabecera.addView(btnAct, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(8) })
        val btnMas = Jtv.botonIcono(this, "⋮") {}
        btnMas.setOnClickListener { menuMas(it) }
        cabecera.addView(btnMas, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(8) })
        raiz.addView(cabecera)

        titulo = TextView(this).apply {
            Jtv.sp(this, 13f)
            setTextColor(Jtv.TEXTO2)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        raiz.addView(titulo, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        // ---- buscador
        val fondoBuscar = Jtv.forma(this, 14f, 10f, intArrayOf(Jtv.conAlfa(Jtv.SUPERFICIE, 0.92f)), Jtv.LINEA, 1.2f)
        buscar = EditText(this).apply {
            hint = "🔍  Buscar canal"
            setHintTextColor(Jtv.TEXTO3)
            setTextColor(Color.WHITE)
            Jtv.sp(this, 15f)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT
            background = fondoBuscar
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnFocusChangeListener { _, f -> fondoBuscar.borde = if (f) Jtv.ELECTRICO else Jtv.LINEA }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = filtrar()
            })
        }
        raiz.addView(buscar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        // ---- categorías (chips)
        filaChips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(2), dp(16), dp(2)) }
        scrollChips = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            addView(filaChips)
        }
        raiz.addView(scrollChips, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        estado = TextView(this).apply {
            setTextColor(Jtv.TEXTO2)
            Jtv.sp(this, 14f)
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(10))
            visibility = View.GONE
        }
        raiz.addView(estado)

        lista = ListView(this).apply {
            divider = null
            dividerHeight = dp(8)
            selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            clipToPadding = false
            setPadding(0, dp(8), 0, dp(24))
            isVerticalScrollBarEnabled = false
            addHeaderView(armarHero(), null, false)
            adapter = adaptador
            setOnItemClickListener { _, _, pos, _ -> reproducir(pos - headerViewsCount) }
            layoutAnimation = android.view.animation.LayoutAnimationController(
                android.view.animation.AnimationSet(true).apply {
                    addAnimation(android.view.animation.AlphaAnimation(0f, 1f))
                    addAnimation(android.view.animation.TranslateAnimation(0f, 0f, dp(18).toFloat(), 0f))
                    duration = 360
                    interpolator = android.view.animation.DecelerateInterpolator(1.6f)
                }, 0.08f)
        }
        raiz.addView(lista, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(2) })

        Firma.poner(this, raiz, Jtv.FONDO, Color.WHITE)
        Jtv.aparecer(cabecera)
    }

    /** Banner principal: el banner oficial de JTV + "Seguir viendo" con el último canal. */
    private fun armarHero(): View {
        val tarjeta = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Jtv.forma(this@MainActivity, 22f, 20f, intArrayOf(Jtv.SUPERFICIE2, Jtv.NAVY), Jtv.LINEA, 1.2f)
            clipToOutline = true
        }
        val imagen = object : ImageView(this) {
            override fun onMeasure(w: Int, h: Int) {
                val ancho = View.MeasureSpec.getSize(w)
                setMeasuredDimension(ancho, (ancho * 9 / 16).coerceAtMost(dp(260)))
            }
        }.apply {
            setImageResource(R.drawable.jtv_banner)
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "JTV"
        }
        val marco = android.widget.FrameLayout(this)
        marco.addView(imagen)
        // suave fundido del banner hacia la tarjeta
        marco.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00000000, 0x00000000, Jtv.conAlfa(Jtv.SUPERFICIE2, 0.95f)))
        }, android.widget.FrameLayout.LayoutParams(-1, -1))
        tarjeta.addView(marco)

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(4), dp(18), dp(18))
        }
        heroEtiqueta = Jtv.etiqueta(this, "Seguir viendo")
        info.addView(heroEtiqueta)
        heroNombre = Jtv.titular(this, "", 22f).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        info.addView(heroNombre, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        info.addView(Jtv.acento(this), LinearLayout.LayoutParams(dp(44), dp(3)).apply { topMargin = dp(8) })
        val botones = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        heroBoton = Jtv.botonPrimario(this, "▶  Ver ahora") { verUltimo() }
        botones.addView(heroBoton, LinearLayout.LayoutParams(0, -2, 1f))
        botones.addView(Jtv.botonSecundario(this, "★  Favoritos") { elegirGrupo(1) },
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(10) })
        info.addView(botones, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        tarjeta.addView(info)

        val envoltura = android.widget.FrameLayout(this).apply { setPadding(0, 0, 0, dp(14)) }
        envoltura.addView(tarjeta)
        Jtv.sombraAzul(tarjeta, 10f)
        Jtv.aparecer(tarjeta, 120)
        return envoltura
    }

    /** Actualiza el banner principal con el último canal visto. */
    private fun pintarHero() {
        if (!::heroNombre.isInitialized) return
        val u = Datos.ultimo(this)
        val c = canales.firstOrNull { it.url == u }
        if (c != null) {
            heroEtiqueta.text = "SEGUIR VIENDO"
            heroNombre.text = c.nombre
            heroBoton.text = "▶  Ver ahora"
        } else {
            heroEtiqueta.text = "BIENVENIDO A JTV"
            heroNombre.text = if (canales.isEmpty()) "Carga tu lista de canales" else "${canales.size} canales en vivo"
            heroBoton.text = "▶  Empezar"
        }
    }

    private fun verUltimo() {
        if (canales.isEmpty()) { menuListas(heroBoton); return }
        val u = Datos.ultimo(this)
        val visibles = canales.filter { !(Datos.ocultarCaidos(this) && caidos.contains(it.url)) }
        val i = visibles.indexOfFirst { it.url == u }.coerceAtLeast(0)
        if (visibles.isEmpty()) return
        Reproduccion.canales = visibles
        Reproduccion.inicio = i
        startActivity(Intent(this, PlayerActivity::class.java))
    }

    private fun pintarChips() {
        filaChips.removeAllViews()
        grupos.forEachIndexed { i, g ->
            val nombre = when (g) { TODOS -> "Todos"; else -> g }
            filaChips.addView(Jtv.chip(this, nombre, i == grupoSel) { elegirGrupo(i) },
                LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        }
    }

    private fun elegirGrupo(i: Int) {
        if (i !in grupos.indices) return
        grupoSel = i
        for (k in 0 until filaChips.childCount) {
            val v = filaChips.getChildAt(k) as TextView
            Jtv.pintarChip(v, k == i)
            if (k == i) { Jtv.pop(v); scrollChips.smoothScrollTo((v.left - dp(24)).coerceAtLeast(0), 0) }
        }
        filtrar()
        lista.scheduleLayoutAnimation()
    }

    private fun mensaje(texto: String?) {
        if (texto == null) estado.visibility = View.GONE
        else { estado.text = texto; estado.visibility = View.VISIBLE }
    }

    // ---------------- menús ----------------
    private fun menuListas(ancla: View) {
        val menu = PopupMenu(this, ancla)
        menu.menu.add(0, 1, 0, "🇪🇨 Canales de Ecuador (gratis)")
        menu.menu.add(0, 4, 0, "🌎 Canales en español (gratis)")
        val sub = menu.menu.addSubMenu(0, 5, 0, "🌎 Más listas en español latino ▸")
        Datos.LISTAS_LATINAS.forEachIndexed { i, l -> sub.add(2, 200 + i, i, l.first) }
        menu.menu.add(0, 2, 1, "📂 Abrir archivo M3U…")
        menu.menu.add(0, 3, 2, "🔗 Pegar enlace de una lista…")
        val recientes = Datos.recientes(this).filter { r -> r.second != Datos.LISTA_ECUADOR && r.second != Datos.LISTA_ESPANOL &&
                Datos.LISTAS_LATINAS.none { it.second == r.second } }
        recientes.forEachIndexed { i, r -> menu.menu.add(1, 100 + i, 10 + i, "🕘 ${r.first}") }
        menu.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> descargarLista(Datos.LISTA_ECUADOR, "Canales de Ecuador")
                4 -> descargarLista(Datos.LISTA_ESPANOL, "Canales en español")
                2 -> abrirArchivo()
                3 -> pedirEnlace()
                5 -> {}
                in 200..299 -> Datos.LISTAS_LATINAS.getOrNull(it.itemId - 200)?.let { l ->
                    descargarLista(l.second, l.first.substringAfter(' ').substringBefore(" ("))
                }
                else -> recientes.getOrNull(it.itemId - 100)?.let { r -> descargarLista(r.second, r.first) }
            }
            true
        }
        menu.show()
    }

    private fun menuMas(ancla: View) {
        val menu = PopupMenu(this, ancla)
        menu.menu.add(0, 8, 0, "🚗 Poner JTV Video en el carro")
        menu.menu.add(0, 9, 0, "🎤 Activar micrófono del carro")
        menu.menu.add(0, 13, 0, "🔄 Buscar actualización")
        menu.menu.add(0, 10, 0, "🎵 Iniciar sesión de TikTok (carro)")
        menu.menu.add(0, 11, 0, "▶ Poner JTV YouTube en el carro")
        menu.menu.add(0, 12, 0, "▶ Iniciar sesión de YouTube (carro)")
        menu.menu.add(0, 14, 0, "🩺 Revisar mis favoritos antes de salir")
        menu.menu.add(0, 15, 0, "📊 Cuánto internet gasta la TV")
        menu.menu.add(0, 5, 0, "🩺 Revisar todos los canales")
        menu.menu.add(0, 6, 0, if (Datos.ocultarCaidos(this)) "👁 Mostrar también los que no funcionan"
                               else "🙈 Ocultar los que no funcionan")
        menu.menu.add(0, 1, 0, "🔄 Actualizar la lista")
        menu.menu.add(0, 2, 1, "💾 Guardar respaldo como…")
        menu.menu.add(0, 3, 2, "♻️ Recuperar respaldo…")
        menu.menu.add(0, 7, 3, "🔧 Diagnóstico Android Auto")
        menu.menu.add(0, 4, 4, "ℹ️ Acerca de")
        menu.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> {
                    val f = Datos.fuenteLista(this)
                    if (f.startsWith("http")) descargarLista(f, Datos.nombreLista(this))
                    else aviso("Esta lista vino de un archivo. Ábrelo otra vez para actualizarla.")
                }
                2 -> startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/json"
                    putExtra(Intent.EXTRA_TITLE, Datos.NOMBRE_RESPALDO)
                }, PEDIR_EXPORTAR)
                3 -> startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }, PEDIR_IMPORTAR)
                10 -> try {
                    startActivity(Intent().setClassName("ec.jat.tv.video", "ec.jat.tv.TikTokActivity"))
                } catch (e: Exception) { aviso("Primero instala o actualiza JTV Video: ⋮ → Poner JTV Video en el carro") }
                5 -> revisarCanales()
                14 -> revisarFavoritos(true)
                15 -> verMegas()
                7 -> verDiagnostico()
                9 -> try {
                    startActivity(Intent().setClassName("ec.jat.tv.video", "ec.jat.tv.PermisosActivity"))
                } catch (e: Exception) {
                    // JTV Video viejo (sin esta pantalla): abrir sus ajustes para dar el permiso a mano
                    try {
                        startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:ec.jat.tv.video")))
                        aviso("En Permisos → Micrófono → Permitir")
                    } catch (e2: Exception) { aviso("Primero instala JTV Video: ⋮ → Poner JTV Video en el carro") }
                }
                8 -> ponerAppCarro(InstaladorVideo.VIDEO)
                13 -> buscarActualizacion()
                11 -> ponerAppCarro(InstaladorVideo.YOUTUBE)
                12 -> try {
                    startActivity(Intent().setClassName("ec.jat.tv.youtube", "ec.jat.tv.YouTubeLoginActivity"))
                } catch (e: Exception) { aviso("Primero instala JTV YouTube: ⋮ → Poner JTV YouTube en el carro") }
                6 -> {
                    Datos.setOcultarCaidos(this, !Datos.ocultarCaidos(this))
                    filtrar()
                }
                4 -> AlertDialog.Builder(this)
                    .setTitle("JTV")
                    .setMessage("Reproductor de listas M3U.\n\n" +
                        "Respaldo automático en Descargas/TVJAT/${Datos.NOMBRE_RESPALDO} " +
                        "(lista, favoritos y último canal).\n\nVersión " +
                        packageManager.getPackageInfo(packageName, 0).versionName)
                    .setPositiveButton("OK", null)
                    .show()
            }
            true
        }
        menu.show()
    }

    /** Muestra lo que pasó en Android Auto (para saber qué falla) y deja compartirlo. */
    private fun verDiagnostico() {
        val texto = "JTV " + packageManager.getPackageInfo(packageName, 0).versionName + "\n" +
            InstaladorVideo.resumen(this) + "\n\n" + Registro.leer(this)
        val vista = TextView(this).apply {
            text = texto
            setTextIsSelectable(true)
            textSize = 14f
            setPadding(40, 20, 40, 20)
        }
        val scroll = android.widget.ScrollView(this).apply { addView(vista) }
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        AlertDialog.Builder(this)
            .setTitle("🔧 Diagnóstico Android Auto")
            .setView(scroll)
            .setPositiveButton("Compartir") { _, _ ->
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"; putExtra(Intent.EXTRA_TEXT, texto)
                }, "Compartir diagnóstico"))
            }
            .setNeutralButton("Borrar") { _, _ -> Registro.borrar(this) }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun abrirArchivo() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }, PEDIR_LISTA)
    }

    private fun pedirEnlace() {
        val campo = EditText(this).apply {
            hint = "https://…/lista.m3u"
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            isSingleLine = true
        }
        AlertDialog.Builder(this)
            .setTitle("Enlace de la lista M3U")
            .setView(campo)
            .setPositiveButton("Abrir") { _, _ ->
                val url = campo.text.toString().trim()
                if (url.startsWith("http")) descargarLista(url, url.substringAfterLast('/').ifEmpty { url })
                else aviso("El enlace debe empezar con http:// o https://")
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            PEDIR_PERMISO_INSTALAR -> {
                if (actualizando && android.os.Build.VERSION.SDK_INT >= 26 && packageManager.canRequestPackageInstalls()) siguienteActualizacion()
                else if (android.os.Build.VERSION.SDK_INT >= 26 && packageManager.canRequestPackageInstalls()) instalarApp(appEnCurso)
                else aviso("Falta activar el permiso para que JTV pueda instalar")
                return
            }
            PEDIR_DESINSTALAR -> {
                if (!appEnCurso.estado(this).instalada) descargarEInstalar(appEnCurso)
                else aviso("No se quitó la versión anterior. Vuelve a intentar.")
                return
            }
            PEDIR_INSTALAR -> {
                if (actualizando) { Registro.anotar(this, "🔄 " + appEnCurso.resumen(this)); siguienteActualizacion() }
                else resultadoApp(appEnCurso)
                return
            }
            PEDIR_ACTUALIZAR -> { actualizando = false; return }
        }
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        when (requestCode) {
            PEDIR_LISTA -> leerArchivo(uri)
            PEDIR_EXPORTAR -> try {
                Datos.exportar(this, uri); aviso("Respaldo guardado ✔")
            } catch (e: Exception) { aviso("No se pudo guardar: ${e.message}") }
            PEDIR_IMPORTAR -> try {
                val n = Datos.importar(this, uri)
                favoritos = Datos.favoritos(this)
                caidos = Datos.caidos(this)
                Datos.textoLista(this)?.let { mostrarLista(it) }
                aviso("Respaldo recuperado: $n canales ✔")
            } catch (e: Exception) { aviso("No se pudo recuperar: ${e.message}") }
        }
    }

    // ---------------- cargar listas ----------------
    private fun atenderIntent(i: Intent?): Boolean {
        if (i == null) return false
        if (i.action == Intent.ACTION_VIEW && i.data != null) {
            leerArchivo(i.data!!)
            return true
        }
        if (i.action == Intent.ACTION_SEND) {
            val t = i.getStringExtra(Intent.EXTRA_TEXT)?.trim() ?: return false
            val url = Regex("""https?://\S+""").find(t)?.value
            if (url != null) { descargarLista(url, url.substringAfterLast('/')); return true }
            if (t.contains("#EXTINF")) { cargarTexto(t, "Lista compartida", "compartida"); return true }
        }
        return false
    }

    private fun leerArchivo(uri: Uri) {
        try {
            val texto = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
            cargarTexto(texto, nombreDe(uri), "archivo")
        } catch (e: Exception) {
            aviso("No se pudo abrir el archivo: ${e.message}")
        }
    }

    private fun nombreDe(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) return it.getString(0)
            }
        } catch (e: Exception) { }
        return uri.lastPathSegment ?: "Lista"
    }

    private fun descargarLista(url: String, nombre: String) {
        mensaje("Descargando lista…")
        thread {
            try {
                val texto = M3u.descargar(url)
                runOnUiThread { cargarTexto(texto, nombre, url) }
            } catch (e: Exception) {
                runOnUiThread {
                    val previa = Datos.textoLista(this)
                    mensaje(if (previa == null) "No se pudo descargar la lista. Revisa el internet." else null)
                    aviso("No se pudo descargar: ${e.message}")
                }
            }
        }
    }

    private fun cargarTexto(texto: String, nombre: String, fuente: String) {
        val leidos = M3u.leer(texto)
        if (leidos.isEmpty()) {
            mensaje(null)
            aviso("Ese archivo no tiene canales M3U")
            return
        }
        Datos.guardarLista(this, texto, nombre, fuente)
        caidos = emptySet()
        mostrarLista(texto)
        aviso("${leidos.size} canales cargados. Revisando cuáles funcionan…")
        revisarCanales()
    }

    private fun mostrarLista(texto: String) {
        canales = M3u.leer(texto)
        ponerTitulo()
        val nombresGrupo = canales.flatMap { it.grupo.split(';') }
            .map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
        val anterior = grupos.getOrNull(grupoSel)
        grupos = listOf(TODOS, FAVORITOS) + nombresGrupo
        grupoSel = grupos.indexOf(anterior).coerceAtLeast(0)
        pintarChips()
        pintarHero()
        filtrar()
    }

    private fun ponerTitulo(progreso: String? = null) {
        val base = "${Datos.nombreLista(this).ifEmpty { "Lista" }} · ${canales.size} canales"
        titulo.text = when {
            progreso != null -> "$base · $progreso"
            Datos.fechaRevision(this).isNotEmpty() -> "$base · ${canales.count { it.url !in caidos }} funcionan"
            else -> base
        }
    }

    private fun revisarCanales() {
        if (revisando || canales.isEmpty()) return
        revisando = true
        val lista = canales
        ponerTitulo("🩺 revisando…")
        thread {
            Revisar.revisar(lista,
                progreso = { h, t -> runOnUiThread { ponerTitulo("🩺 revisando $h/$t…") } },
                fin = { muertos ->
                    runOnUiThread {
                        revisando = false
                        if (lista !== canales) return@runOnUiThread   // cambiaron de lista mientras tanto
                        if (muertos.size >= lista.size) {       // fallaron TODOS: no son los canales, es el internet
                            ponerTitulo(); aviso("No se pudo revisar: parece que no hay internet. No se escondió ningún canal.")
                            return@runOnUiThread
                        }
                        Datos.guardarRevision(this, muertos)
                        caidos = muertos
                        ponerTitulo()
                        filtrar()
                        val ok = lista.count { it.url !in muertos }
                        aviso("✔ Funcionan $ok de ${lista.size} canales" +
                            if (Datos.ocultarCaidos(this) && muertos.isNotEmpty()) ". Los demás quedaron ocultos." else "")
                    }
                })
            runOnUiThread { revisando = false }
        }
    }

    private fun filtrar() {
        val q = buscar.text.toString().trim().lowercase()
        val g = grupos.getOrNull(grupoSel) ?: TODOS
        val ocultar = Datos.ocultarCaidos(this)
        filtrados = canales.filter { c ->
            !(ocultar && g != FAVORITOS && caidos.contains(c.url)) &&      // un favorito nunca se esconde
            (q.isEmpty() || c.nombre.lowercase().contains(q)) &&
                when (g) {
                    TODOS -> true
                    FAVORITOS -> favoritos.contains(c.url)
                    else -> c.grupo.split(';').any { it.trim() == g }
                }
        }
        adaptador.notifyDataSetChanged()
        mensaje(when {
            canales.isEmpty() -> null
            filtrados.isEmpty() && g == FAVORITOS -> "Aún no tienes favoritos. Toca ☆ junto a un canal."
            filtrados.isEmpty() -> "No hay canales con ese nombre."
            else -> null
        })
    }

    private fun reproducir(pos: Int) {
        if (pos !in filtrados.indices) return
        // primero lo que se estaba viendo (favoritos, grupo o búsqueda) y después los demás, para poder escoger cualquiera
        val ya = filtrados.mapTo(HashSet()) { it.url }
        val ocultar = Datos.ocultarCaidos(this)
        Reproduccion.canales = filtrados + canales.filter { it.url !in ya && !(ocultar && it.url in caidos) }
        Reproduccion.inicio = pos
        startActivity(Intent(this, PlayerActivity::class.java))
    }

    // ---------------- filas de la lista (tarjetas JTV) ----------------
    private inner class Adaptador : BaseAdapter() {
        override fun getCount() = filtrados.size
        override fun getItem(p: Int) = filtrados[p]
        override fun getItemId(p: Int) = p.toLong()

        override fun getView(p: Int, convertView: View?, parent: ViewGroup?): View {
            val fila = (convertView as? LinearLayout) ?: crearFila()
            val c = filtrados[p]
            val logo = (fila.getChildAt(0) as android.widget.FrameLayout).getChildAt(0) as ImageView
            val textos = fila.getChildAt(1) as LinearLayout
            val estrella = fila.getChildAt(2) as TextView
            val caido = caidos.contains(c.url)
            val viendo = c.url == Datos.ultimo(this@MainActivity)
            (textos.getChildAt(0) as TextView).text = (if (caido) "✖ " else "") + c.nombre
            fila.alpha = if (caido) 0.45f else 1f
            val sub = textos.getChildAt(1) as LinearLayout
            val subTexto = sub.getChildAt(1) as TextView
            sub.getChildAt(0).visibility = if (viendo && !caido) View.VISIBLE else View.GONE
            subTexto.text = if (caido) "No responde (última revisión)" else c.grupo.replace(";", " · ")
            subTexto.visibility = if (subTexto.text.isEmpty()) View.GONE else View.VISIBLE
            (fila.background as? Jtv.Forma)?.let { f ->
                f.borde = if (viendo) Jtv.ELECTRICO else Jtv.LINEA
                f.colores = if (viendo) intArrayOf(0xFF1A2A78.toInt(), Jtv.SUPERFICIE) else Jtv.TARJETA
            }
            Logos.poner(logo, c.logo)
            val fav = favoritos.contains(c.url)
            estrella.text = if (fav) "★" else "☆"
            estrella.setTextColor(if (fav) Jtv.ORO else Jtv.TEXTO3)
            estrella.setOnClickListener {
                Jtv.pop(estrella)
                Datos.cambiarFavorito(this@MainActivity, c.url)
                favoritos = Datos.favoritos(this@MainActivity)
                estrella.postDelayed({ filtrar() }, 220)
            }
            return fila
        }

        private fun crearFila(): LinearLayout {
            val ctx = this@MainActivity
            val fila = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Jtv.forma(ctx, 16f, 12f, Jtv.TARJETA, Jtv.LINEA, 1f)
                foreground = android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(Jtv.conAlfa(Jtv.CIELO, 0.25f)), null,
                    (background as Jtv.Forma).copia())
                setPadding(dp(10), dp(10), dp(4), dp(10))
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            }
            val caja = android.widget.FrameLayout(ctx).apply {
                background = Jtv.forma(ctx, 12f, 8f, intArrayOf(0xFF1B2766.toInt(), 0xFF0E1745.toInt()))
                clipToOutline = true
                setPadding(dp(6), dp(6), dp(6), dp(6))
            }
            caja.addView(ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER }, android.widget.FrameLayout.LayoutParams(-1, -1))
            fila.addView(caja, LinearLayout.LayoutParams(dp(64), dp(48)))
            val textos = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), 0, dp(4), 0)
            }
            textos.addView(TextView(ctx).apply {
                setTextColor(Color.WHITE); Jtv.sp(this, 16f); maxLines = 2
                typeface = Jtv.titulo(ctx)
            })
            val sub = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            sub.addView(Jtv.insigniaVivo(ctx, chica = true).apply { text = "▶ VIENDO" },
                LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
            sub.addView(TextView(ctx).apply { setTextColor(Jtv.TEXTO3); Jtv.sp(this, 12.5f); maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END })
            textos.addView(sub, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
            fila.addView(textos, LinearLayout.LayoutParams(0, -2, 1f))
            fila.addView(TextView(ctx).apply {
                Jtv.sp(this, 26f)
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
            return fila
        }
    }
}
