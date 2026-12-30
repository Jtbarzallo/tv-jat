> 📌 **Regla fija de Jorge (24 dic 2026), para todas las aplicaciones:** estar siempre a la vanguardia.
> En cada cambio: hacer lluvia de ideas, buscar mejoras en cualquier aspecto (no solo las que pide Jorge), avisarle y proponerle innovaciones. Lo propuesto se anota en la lista de mejoras y lo hecho, aquí.

## 30 dic 2026 (2) — ✨ Las 6 ideas: que siempre haya algo que ver
**Pedido de Jorge:** aplicar todas las ideas de la lluvia de ideas.

**Checklist** (código común en `Ayudas.kt`, igual en celular y carro)
- [x] Dirección de repuesto: si un canal falla, prueba hasta 5 direcciones con el mismo nombre (de su lista y de las listas de Ecuador). Nombres genéricos ("Canal 5") no: podría ser otro canal. Si no existe otra dirección, avisa.
- [x] Favoritos antes de salir: sola con WiFi (cada 12 h como mucho) o en ⋮ → "Revisar mis favoritos antes de salir". Dice cuáles fallan y cuáles tienen otra señal.
- [x] Calidad automática: 2 pausas por internet lento en 2 min bajan un escalón (1080 → 720 → 480) sin cambiar la elegida. Se quita tocando Calidad o al volver a abrir. De paso: cambiar la calidad ahora sí se nota en el canal que se graba.
- [x] Megas: plan y WiFi, hoy y mes, en ⚙ Ajustes y en ⋮. No cuenta lo que el grabador entrega dentro del celular, ni TikTok ni YouTube.
- [x] Apagado automático: nunca / 30 / 60 min sin tocar nada, avisa 1 min antes. También al desconectarse el carro.
- [x] Botones y letras 1,3 veces más grandes en el carro (1,2 los botones del celular). Se cambia en ⚙ Ajustes.
- [x] Respaldo: apagado automático, tamaño y megas van en respaldo_tv_jat.json. Los repuestos no: se bajan solos otra vez.
- [x] Pruebas: `VideoCarroTest.kt`, 14 pruebas; atraparon un error que cerraba la app al abrirla. Pantalla dibujada y revisada en 800x480 y 1280x720. El reproductor del celular solo se compiló, sin prueba propia.
- [ ] Falta: probar en el carro (Jorge).

## 30 dic 2026 — 📺 Un solo canal, botones que no responden y Apagar que no apaga
**Reporte de Jorge:** solo deja escoger Ecuavisa; los botones para escoger no funcionan; el botón de apagado no sirve.

**Encontrado (en el código):** (1) la revisión automática marcaba "no responde" a los favoritos que fallaron una vez y el carro los escondía hasta la próxima revisión; sin internet marcaba todos; (2) si un canal fallaba, Anterior/Siguiente cambiaban de canal pero no lo arrancaban; (3) al escoger un canal caído, la app saltaba sola hasta uno que sirviera; (4) al Apagar quedaban reintentos pendientes que volvían a prender el canal. Falta confirmar en el carro que esto era todo.

**Checklist**
- [x] Un favorito nunca se esconde: si falló sale "✖ No respondió", y se desmarca solo cuando vuelve a verse.
- [x] Si la revisión falla en TODOS los canales (sin internet), no se guarda.
- [x] Anterior / Siguiente arrancan siempre y dan la vuelta al final. Con un solo favorito, lo avisa.
- [x] El canal escogido ya no salta a otro: avisa que no responde.
- [x] Apagar: quita reintentos, vacía el reproductor, calla el modo radio. Si el carro no cierra la ventana, queda "⏻ Apagado"; al tocar o reabrir prende en el mismo canal.
- [x] Botón ⏻ también al costado de la pantalla del carro.
- [x] Celular: los mismos arreglos; además, al entrar por Favoritos se puede escoger cualquier otro canal.
- [x] Pruebas duras del reproductor del carro (`VideoCarroTest.kt`, 8 pruebas); corren solas antes de publicar. El celular solo se compiló, sin prueba propia.
- [x] Respaldo: sin datos nuevos.
- [ ] Falta: probar en el carro (Jorge). Hay que actualizar JTV y también JTV Video.

## 20 dic 2026 — 🔴 Ícono nuevo: sello de cera
- Ícono cambiado al sello de cera de JAT (dibujado por código, liviano): cera gruesa con relieve, brillo y burbujas; símbolo de la app en metal cromado. Colores por tipo: rojo = música, verde oscuro = estudio, azul = trabajo, negro = herramientas.
- Archivos: res/drawable/jat_sello_bg.xml, jat_sello_fg.xml, mipmap-anydpi-v26/jat_sello.xml y PNG por densidad (si es Android); .ico / favicon / sello.png según el programa. Los íconos viejos quedan sin usar.
