> 📌 **Regla fija de Jorge (24 dic 2026), para todas las aplicaciones:** estar siempre a la vanguardia.
> En cada cambio: hacer lluvia de ideas, buscar mejoras en cualquier aspecto (no solo las que pide Jorge), avisarle y proponerle innovaciones. Lo propuesto se anota en la lista de mejoras y lo hecho, aquí.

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
