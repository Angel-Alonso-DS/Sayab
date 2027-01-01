Trabajo nocturno sin supervisión. Rama: hito/p6b-alineacion-visual. El usuario no estará disponible: este plan ya está aprobado y no necesitas presentarlo.

REGLAS
- No hagas push, no crees ramas ni merges y no desactives la firma. Al terminar, deja el script de commits firmados como siempre.
- No agregues dependencias. Usa solo datos ficticios.
- No amplíes el alcance. Si algo queda fuera de la lista o necesita una decisión, anótalo en el informe en «Pendiente de decisión» y sigue con lo demás.
- Si un punto sigue fallando tras 3 intentos, déjalo, documenta la causa y sigue con el siguiente.
- Primero, guarda este texto como docs/hitos/P6b_ANEXO_PRUEBA_MANUAL.md.

CONTEXTO
Prueba manual en Windows al 150 %: funcionan Esc, el clic fuera, Tab, el bloqueo y la cuadrícula ampliada (cita de las 02:40). Decisión D-044: actualizaciones manuales, sin búsqueda automática ni firma de código en el MVP.

TAREAS
1. Actualización del MSI. Hoy todas las compilaciones salen con la versión 0.0.1 y sin upgrade UUID, y Windows responde «Ya está instalada otra versión».
   - --win-upgrade-uuid fijo: genéralo una vez y déjalo en el workflow.
   - Versión 0.6.<github.run_number> en el app-image y en el MSI, desde una sola fuente (también para el nombre del jar; en local, por ejemplo, 0.6.0). Límites de MSI: 255.255.65535.
   - «Versión X» en la tarjeta de inicio de sesión (texto-secundario, 13 px). Léela de jpackage.app-version (verifica que jpackage la define); si no existe, muestra «desarrollo».
   - Documenta en el informe la prueba que hará el usuario: instalar N y luego N+1 encima, sin error y con los datos intactos. Aclara que la 0.0.1 actual se desinstala a mano una sola vez.
2. Texto borroso en Windows. Las fuentes no traen hinting (0 glifos con instrucciones).
   - Aplica -fx-font-smoothing-type: lcd a todos los nodos de texto, incluidos los campos y las tablas.
   - Revisa dónde LCD vuelve a gris (fondos translúcidos, efectos, diálogos) y anótalo.
   - No cambies las fuentes. En Linux no se puede evaluar: el usuario lo validará en Windows.
3. La barra lateral salta 1 px al hacer clic en Agenda, pero no con Tab (en las capturas, Inicio pasa de y=374 a y=375).
   - Hipótesis: está centrada respecto a una altura que depende del contenido (los resultados de búsqueda empujan la cuadrícula), o un estado pressed/armed cambia el grosor del borde.
   - Confirma la causa antes de corregir. Ancla la barra arriba, con posiciones independientes del contenido; usa el mismo grosor de borde en todos los estados; revisa snapToPixel.
   - Prueba automática: la posición de la barra no cambia después de clics y búsquedas.
4. Inicio sin barra de desplazamiento a 1366×768 (100 %) ni a 1280×720 (1920×1080 al 150 %). Hoy, a 1366×768, «Últimos pacientes» queda cortado.
   - Compacta las tarjetas del Inicio (relleno y separación) sin bajar de 15/13 px.
   - Si no cabe, anota la alternativa en «Pendiente de decisión», sin implementarla.
5. Detalles menores:
   - «—» en las celdas vacías de Sexo.
   - Conflicto de horario → «Ese horario se cruza con la cita de <Nombre> (11:40 a 12:30). Elija otra hora.», con prueba. No debe aparecer en el log.
   - Con el filtro Archivados, oculta la columna Acción si no hay acción disponible.
   - La etiqueta de estado alineada verticalmente con la fila (compensación de Baloo 2).
   - La lista de pacientes de Agendar con el radio y el fondo de los demás contenedores.
   - Flechas del minicalendario y de la paginación con un área de clic mínima de 32×32.
   - Resultados de la búsqueda en Agenda como lista flotante bajo el campo, sin empujar la cuadrícula; se cierra con Esc y con un clic fuera.
   - Si sigue pendiente: quitar «(obligatorio)» en Agendar cita (paciente nuevo).
   - Bajar a INFO los rechazos esperados que hoy se registran como SEVERE, sin datos clínicos.

AL TERMINAR
- ./gradlew test completo en verde, sin perder pruebas (había 261).
- Capturas en Linux a 1366×768 y 1280×720 de Inicio, Pacientes, Agenda (Semana con búsqueda abierta) y Agendar, en docs/hitos/capturas-p6b/.
- Actualiza el informe de P6b: qué se hizo, la causa confirmada del punto 3, qué debe probar el usuario en Windows y «Pendiente de decisión».
- Deja el script de commits firmados, con un commit por tarea, y un resumen final de 10 líneas como máximo.
