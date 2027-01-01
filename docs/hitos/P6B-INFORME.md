# P6b — Informe

Rama `hito/p6b-alineacion-visual`, desde `hito/p6-interfaz-base`. Plan en `P6B-PLAN.md` (aprobado por adelantado, D-041). **Estado: implementado y con pruebas en verde en Linux, Sin ejecutar en Windows.** Sin push, dependencias nuevas, cambios de esquema ni red. Incluye el seguimiento D-042, las correcciones de la auditoría (§2) y las de la prueba manual en Windows al 150 % (§7; encargo en [`P6b_ANEXO_PRUEBA_MANUAL.md`](P6b_ANEXO_PRUEBA_MANUAL.md)).

## 1. Pendiente

### Pendiente de decisión

**De D-046 y D-047**

- **«Sus datos» (primer arranque)** conserva «Falta: …», porque sus campos no tienen mensaje propio.
- **Listas cerradas:** ↓ ya no cambia el valor; ↑ todavía sí. No se pidió cambiarlo.

**Anteriores**

1. **Con las dos franjas a la vez, Inicio vuelve a desplazarse:** justo después de fallar el respaldo al bloquear aparece además la franja general de la aplicación; con ella y la de respaldo atrasado sobran 15 px a 1366×689 y 63 px a 1280×641. Al cerrarla con «Entendido», cabe. No se tocó esa franja.
2. **El aviso ya no cruza toda la página:** está sobre «Agenda de hoy», junto a las tarjetas, para que sea la tabla la que ceda la altura (§8).
3. **Títulos en gris (D-045):** el encargo dice «20 px o más», pero también enumera títulos de sección (16 px) y de diálogo (18 px). Se siguió la enumeración. Si vale el límite de tamaño, esos dos vuelven a LCD.
4. **Texto en gris en el botón principal.** Su sombra interior probablemente impida el suavizado LCD. Si en Windows se ve borroso, la opción es quitar la sombra (es del diseño).
5. **Borroso aun con LCD.** En Linux, etiquetas, botones y campos ya usaban LCD por defecto. Si en Windows siguen borrosos, la causa probable es la falta de *hinting* y habría que decidir sobre las fuentes.
6. **La barra lateral ya no sigue el diseño:** queda anclada arriba, como se pidió; el diseño pone «Sayab» en la mitad superior.

### Decisiones aceptadas en la auditoría

1. Las entradas desactivadas quedan en `#8A8C94`, con contraste 3:1.
2. «Citas de hoy» no cuenta las canceladas; «Últimos pacientes» usa el alta o la última cita ocurrida y no cancelada, y excluye archivados.

### Sin verificar

- **Anillo de foco de teclado:** está en la hoja de estilo, pero ninguna prueba ni captura lo muestra. Revisar con Tab.
- **Fundido de 120 ms** y reducción de movimiento (`Platform.getPreferences().isReducedMotion()`): sin comprobar en pantalla.
- **Windows** (P6b-11 y P6b-12).

### Observado y no cambiado

- En la vista Semana caben unos 9 caracteres del nombre; el nombre completo está en el tooltip, que ninguna captura muestra.
- En el alta, los apellidos conservan «(al menos uno)»: no son obligatorios los dos.
- A 1200 px de ancho, «+ Agendar cita» de la Agenda baja a una segunda línea; **se acepta**. Con las fuentes del diseño, en Linux cabe en una sola a 1200×640 (revisión propia, sin captura en el repositorio); en Windows está sin comprobar.

## 2. Hecho

- **(a)** Carga de fuentes, tokens de §2, sin tarjetas blancas ni sombras (salvo la del botón principal), menú sobre marfil con íconos y dos grupos, encabezado, contenedor principal, foco visible, prueba de contraste.
- **(b)** Las 7 correcciones. Esc y clic fuera cierran avisos y detalle; un formulario con cambios pregunta; las confirmaciones solo se cierran con sus botones, con «Volver» destacado. Fundido de los diálogos. Campos obligatorios marcados y errores que nombran solo lo que falta (también en agendar, datos de la médica y restaurar).
- **(c)** Inicio con «Agenda de hoy», las cuatro tarjetas, «Últimos pacientes» y avisos con «Entendido». Pacientes con totales, filtro Activos/Archivados, páginas numeradas, Edad, Última consulta y «+ Agendar cita». Consulta nueva `Patients.recent`.
- **(d)** Agenda con botones de píldora, panel derecho (minicalendario, «Ver esta semana», «Citas de hoy»), búsqueda con resaltado, columna de hoy, línea de la hora y panel que se estrecha o pasa abajo según el ancho. Los bloques se abren también con el teclado (Enter).

**Seguimiento D-042**

- Fechas: se **escriben** como `dd/mm/aaaa` en los campos de fecha y se **muestran** como `10/AGO/2026` (D-038) en tablas, encabezados, ficha, detalle, búsqueda y listas.
- Vista Semana: cada bloque tiene la hora en una línea y el nombre en otra, sin salto y con «…»; tooltip con el nombre completo. La vista Día conserva una línea.
- La barra de la Agenda se compactó para que las fechas más largas quepan a 1280.
- Fuentes Nunito y Baloo 2 estáticas, con sus OFL, en `src/main/resources/fonts/`. La negrita se dibuja en Linux, así que se quitó `sayab-linux.css` (el arreglo con DejaVu). Si falta un archivo, la aplicación abre igual con la fuente del sistema en su lugar y anota en el log cuál faltó; que el paquete las traiga todas lo comprueba la compilación.
- Íconos: el trazo se lee de los SVG oficiales en `src/main/resources/icons/`, con la licencia Apache 2.0; se escalan desde su `viewBox` de 960. El de «No se presentó» es ahora `block`.
- Pacientes deja margen para la barra de desplazamiento, como Inicio.
- Baloo 2 es la versión con **dígitos tabulares** (ver `ORIGEN.md`): horas, teléfonos y fechas se alinean. Una prueba comprueba que 0–9 miden lo mismo en los tres pesos.
- La caja de línea de Baloo 2 mide 1.6 em y el texto quedaba alto: botones, campos, combos, píldora del menú y paginación llevan el relleno superior 2 px mayor que el inferior, sin cambiar de alto. Medido en las capturas, el texto queda con 1 px de diferencia entre arriba y abajo. Las filas de tabla siguen en 40 px.
- Excepción: el enlace «+ Agendar cita» de las tablas no lleva ese relleno, para quedar alineado con el texto de su fila.

**Origen de los recursos:** [`docs/ORIGEN.md`](../ORIGEN.md) (copia del `ORIGEN.md` del kit). Fuentes: google/fonts, instancias estáticas generadas con fontTools a partir de las variables, OFL 1.1. Íconos: Material Symbols Rounded, relleno, de google/material-design-icons, Apache 2.0.

**Correcciones de la auditoría**

| Corrección | Prueba o captura |
|---|---|
| La Agenda abre en la primera cita (o en la hora actual, si es antes) con 20 px de margen, sin bloques cortados arriba | `AgendaLayoutTest.itLeavesAMargin…`, `p6bTheAgendaOpens…`, capturas `09` y `09b` |
| La cancelada en franja lateral no lleva texto; tooltip «Cancelada: hora, nombre» | `p6bACancelledStrip…`, captura `09` |
| Detalle en tres grupos, «Cancelar cita» en color de error y «Cerrar» terciario abajo a la derecha | Captura `10` |
| Tablas, listas y campos a 15 px; etiquetas y ayudas a 13 px; nada cortado a 1280×672 ni 1200×640 | `p6bNothingIsCut…` (fuera de los bloques de la agenda, que se recortan con «…» a propósito) |
| Alta: «(opcional)» solo en CURP, correo y dirección, nota de obligatorios y resumen de errores arriba, a la vista | Captura `07b` |
| Bloqueo: cuenta atrás en vivo y «Desbloquear» desactivado | `p6bTheLockScreen…`, captura `12c` |
| `CLAUDE.md`, `GUIA_VISUAL.md` y el tamaño de 15 px en `DISENO_VISUAL.md` | — |

## 3. Criterios

| ID | Estado | Evidencia |
|---|---|---|
| P6b-01 | Cumplido (T) en Linux | `FontsTest`, `WindowTest.p6b01*` |
| P6b-02 | Cumplido (T), con la decisión 3 | `StyleTest.p6b02*` |
| P6b-03 | Capturas hechas; I pendiente del usuario | §5 |
| P6b-04 | Cumplido (T) | `ScreenModelsTest.p6b04*` |
| P6b-05 | Cumplido (T) | `ScreenModelsTest.p6b05*`, `WindowTest.p6b05*` |
| P6b-06 | Cumplido (T) | `ScreenModelsTest.p6b06*`, `WindowTest.p6b06*` |
| P6b-07 | Cumplido (T) | `WindowTest.p6b07*` |
| P6b-08 | T cumplida; I pendiente | Tabla siguiente |
| P6b-09 | I pendiente del usuario | `capturas-p6b/`; revisé una muestra, también a 1200×640, sin cortes |
| P6b-10 | Cumplido (T) | Suite completa |
| P6b-11 | **Pendiente** | Requiere push |
| P6b-12 | **Pendiente** | §6 |

| Corrección | Prueba o captura |
|---|---|
| 1. Fecha escrita a mano | `p6b08ATypedDate…` (modelo) y `p6b08ADateTypedInItsBox…` (ventana) |
| 2. Solo lo que falta, resaltado | `p6b08TheErrorNamesOnly…`, captura `07b` |
| 3. Formato de fecha (ajustado por D-042) | `p6bDatesAreShown…`; capturas `07b` (escritura), `08` y `10` (lectura) |
| 4. «La contraseña cumple los requisitos.» | `AccessCycleTest.p602*` |
| 5. Bloques (ajustado por D-042) | `p6bAWeekBlockHasTheTime…`, capturas `09` y `09b` |
| 6. Espera por intentos | `p604*`, `p6b08WhileAskedToWait…`, captura `15` |
| 7. Columna de hoy y línea de la hora | `p6b06TodayAndTheTime…`, captura `09` |

## 4. Evidencias

```
nix develop -c ./gradlew --offline check --rerun-tasks    BUILD SUCCESSFUL
327 pruebas, 0 fallas, 0 omitidas (antes 290; 261 antes de la primera prueba manual)
nix develop -c ./gradlew --offline screenshots            BUILD SUCCESSFUL
```

## 5. Capturas

En `capturas-p6b/`, con datos ficticios, a 1280×832 y 1280×672; además, Inicio, Pacientes, Agenda con la búsqueda abierta y Agendar a 1366×689 y 1280×641 (área de cliente con la ventana maximizada), con la franja de prototipo y 12 citas en el día; Inicio con el aviso de respaldo atrasado (`05b`) e Inicio a 1920×1009. Las del diseño oficial **no se publican**; están en la copia local.

| Pantalla | Sayab | Diseño oficial (local) |
|---|---|---|
| Inicio | ![Inicio](capturas-p6b/05-inicio-1280x832.png) | `.local/referencias/diseno_oficial_1x.png`, arriba a la izquierda |
| Pacientes | ![Pacientes](capturas-p6b/06-pacientes-1280x832.png) | la misma imagen, arriba a la derecha |
| Agenda | ![Agenda](capturas-p6b/09-agenda-semana-1280x832.png) | la misma imagen, abajo |

### Diferencias que quedan

| Diferencia | Motivo |
|---|---|
| Bloques y estados con color, no grises | U-UI-2 |
| Sin «Filtro» en Agenda; en Pacientes es Activos/Archivados | Diseño §4, F2-P9 |
| Sin «+ Nueva consulta»; «Última consulta» con «—» | P7 |
| Cuarta tarjeta «Notas por cerrar» | U-VIS-2 |
| Rango de fechas en la barra de la Agenda, no el mes | Diseño §4.3 |
| Tablas sin líneas verticales | Diseño §1 y §5: filas separadas por líneas |
| «Apellidos, Nombre» y horas «09:00» | Se conserva lo de P6 |
| Día elegido en azul; campos con borde más oscuro | Diseño §2.1, U-VIS-3 |
| «Sayab» y «Cerrar sesión» | El diseño usa otro nombre y repite «Configuración» |

## 6. Pruebas manuales en Windows 11 (P6b-12)

Con el artefacto del prototipo y **solo datos ficticios**. Además de la lista de `P6-INFORME.md` §6 (las fechas se escriben como `dd/mm/aaaa`, se ven como `10/AGO/2026` y los botones dicen «+ Nuevo paciente» y «Guardar paciente»):

1. Recorra Inicio, Pacientes y Agenda junto al diseño: letras Nunito y Baloo 2, con la negrita en botones, menú y encabezado, e íconos completos.
2. Escriba a mano la fecha de nacimiento y pulse «Guardar paciente» sin salir del campo.
3. Guarde un alta vacía: cada campo que falta se marca en rojo.
4. En un detalle de cita y en un aviso, pruebe Esc y un clic fuera. En «Agendar cita», escriba algo antes: debe preguntar. En «Archivar», ni Esc ni el clic fuera deben cerrar.
5. Recorra una pantalla solo con Tab: el foco se ve en todo.
6. En la Agenda, use el minicalendario, la búsqueda y «Ver esta semana». Pase el ratón sobre una cita: debe verse el nombre completo; sobre la franja de una cancelada, «Cancelada: hora, nombre». Equivoque la contraseña en el bloqueo hasta que pida esperar: el botón se apaga y la cuenta baja.
7. Active «reducir movimiento» en Windows: los diálogos aparecen sin fundido.
8. Lo que faltó en P6: bloqueo a los 10 minutos, cierre con la X y escala de 150 %.

## 7. Correcciones de la prueba manual (D-044)

### Hecho

| Tarea | Cambio | Prueba |
|---|---|---|
| 1. Actualización del MSI | `--win-upgrade-uuid` fijo en `windows-package.yml`; versión `0.6.<run_number>` definida solo en `build.gradle` (`-PbuildNumber`, 0 en local), que la escribe en `build/jpackage/version.txt` para jpackage; «Versión X» en el inicio de sesión | `theLoginCardSaysWhichVersionIsInstalled` |
| 2. Texto borroso | `-fx-font-smoothing-type: lcd` a todos los textos; en la práctica cambia los de la agenda, que estaban en gris | `everyTextIsSmoothedForAnLcdScreen` |
| 3. Salto de la barra | Barra anclada arriba, sin espaciadores | `theSideMenuStaysWhereItIs…` (falla con el código anterior) |
| 4. Inicio | Menos relleno y separación; tarjetas a 15 px; filas de 40 px sin cambio (ampliado en §8) | `homeNeedsNoScrollBarWithTwelveAppointments` |
| 5. Sexo vacío | «—» | `anUnknownSexIsADash…` |
| 5. Horario ocupado | «Ese horario se cruza con la cita de … (10:00 a 10:30). Elija otra hora.», al agendar y al reprogramar. El nombre se compone en la interfaz; la excepción no lleva datos | `aTakenTimeSaysWithWhom…`, `movingAnAppointment…` |
| 5. Archivados | Sin columna «Acción» | `theArrowsCanBeHit…` |
| 5. Etiqueta de estado | Era un `Text` suelto, cerca de 1 px más alto que su fila; ahora es un `Label` | `theStateOfARowSitsOnTheLine…` |
| 5. Lista de Agendar, flechas | Mismo radio y fondo que lo demás; mínimo 32×32 | captura `11`; `theArrowsCanBeHit…` |
| 5. Búsqueda de la Agenda | Lista flotante; Esc y clic fuera la cierran (lo escrito se conserva; el clic que la cierra no agenda) | `theSearchOfTheAgendaFloats…` |
| 5. «(obligatorio)» | Quitado de «Paciente nuevo» | `anUnknownSexIsADash…` |
| 5. Log | Rechazos esperados en `INFO`; lo demás sigue en `SEVERE` | `aTakenTimeSaysWithWhom…`, `aWrongPasswordIsNotAFailure…` |

Además:

- La búsqueda flotante destapó un error: al elegir una cita de la semana que se ve, la rejilla no se volvía a dibujar y no la marcaba. Corregido (`p6b06ChoosingWhatWasSearched…`).
- La JVM de pruebas pasa a `maxHeapSize = '1g'` (causa en §8).

### Causa confirmada del salto de 1 px (tarea 3)

Ninguna de las dos hipótesis. `MainView` ligaba la altura preferida del espaciador de abajo a la altura del de arriba, así que cada pasada de *layout* dependía de la anterior. Medido pasada a pasada, la posición de «Inicio» fue 245, 224, 234, 229, 232 con 832 px de alto (converge oscilando) y 177, 178, 177, 178 con 672 (no converge). Un clic provoca una pasada y Tab no. El grosor de borde ya era igual en todos los estados (la prueba lo comprueba) y `snapToPixel` queda como está.

### Dónde LCD vuelve a gris (tarea 2)

- **Visto en el código de JavaFX** (`BaseShaderGraphics.drawString`): texto de color no opaco, composición distinta de `SRC_OVER` o destino con MSAA.
- **Probable, sin comprobar:** botón principal (sombra interior), controles desactivados (opacidad), diálogos durante el fundido de 120 ms, y las ventanas propias de listas desplegables, calendario y *tooltips* (fondo transparente).
- El fondo atenuado tras un diálogo no cuenta: la tarjeta del diálogo es opaca.

### Actualización del MSI: prueba del usuario

La versión 0.0.1 instalada **se desinstala a mano una sola vez** (Configuración → Aplicaciones): no comparte el código de actualización nuevo. Los datos están en `%LOCALAPPDATA%\Sayab-Prototipo`, fuera de la instalación.

1. Desinstale la 0.0.1 e instale el MSI de una compilación **N**. El inicio de sesión debe decir «Versión 0.6.N».
2. Capture un paciente y una cita ficticios y cierre Sayab.
3. Instale encima el MSI de una compilación posterior (**N+1**), sin desinstalar. No debe dar error.
4. Debe decir «Versión 0.6.N+1», seguir el paciente y la cita, y aparecer **una sola** «Sayab (prototipo)» en Aplicaciones.

El número es el de ejecución del flujo `windows-package`, común a todas las ramas. «Volver a ejecutar» una corrida repite el número: para probar hacen falta dos corridas distintas. El MSI llega a 65535.

### Además, en Windows

1. Nitidez al 100 % y al 150 %: menú, tablas, campos, horas de la agenda, botón principal.
2. La barra lateral no se mueve al hacer clic entre pantallas.
3. A 1366×768 (100 %) y 1920×1080 (150 %): la ventana abre maximizada; al restaurarla ocupa el área útil sin quedar tras la barra de tareas. En una pantalla mayor, al restaurar queda a 1280×832 centrada. Inicio no tiene barra de página, ni al abrir ni maximizada; «Agenda de hoy» se desplaza sola con 12 citas.
4. Búsqueda de la Agenda: abrir, Esc, clic fuera, elegir una cita de la semana visible y otra de otra semana.
5. Agendar y reprogramar sobre una cita existente: debe decir con quién.

**Sin comprobar:** el flujo de GitHub con la versión y el UUID (requiere push); solo se verificó en Linux que jpackage define `jpackage.app-version` y que Gradle nombra el jar `sayab-0.6.N.jar`.

## 8. Ventana inicial, Inicio y memoria de las pruebas

### Ventana inicial

La ventana abre **maximizada** (`stage.setMaximized(true)`). `WindowFit.of(x, y, ancho, alto)`, función pura sobre `Screen.getPrimary().getVisualBounds()`, da el tamaño y la posición al restaurar: 1280×832 centrada en el área útil si cabe entera; si no, toda el área útil. El mínimo es 1200×640, o el área útil si es menor, y en ese caso sale el aviso «Pantalla pequeña». Pruebas: `WindowFitTest` (1366×768 a 100 %, 1920×1080 a 150 %, una donde cabe el diseño, una menor que el mínimo y una barra de tareas arriba y a la izquierda).

Las pruebas y capturas restauran la ventana para fijar su tamaño; **ninguna prueba comprueba que abra maximizada**. **Sin comprobar en Windows:** la apertura maximizada y el tamaño al restaurar.

### Inicio

- «Agenda de hoy» ocupa la altura libre, con un mínimo de encabezado y dos filas, y tiene su propia barra de desplazamiento. «Últimos pacientes» conserva sus 5 filas (`DISENO_VISUAL.md` §4.1).
- Los avisos de Inicio están sobre «Agenda de hoy», más bajos que antes (37 px): su altura sale de la tabla. Encima de toda la página no cabían a 1280×641: la columna de tarjetas no cede.
- Tarjetas: nombre a 13 px y valor a 15 px. El valor va en una línea; un nombre largo en «Próxima cita» termina en «...» (completo en la tabla).
- Pruebas, con 12 citas y franja de prototipo: `homeNeedsNoScrollBarWithTwelveAppointments` (1366×768, 1366×689, 1280×720 y 1280×641) y `homeNeedsNoScrollBarWithTheLateBackupNotice` (1366×689 y 1280×641; provoca el atraso de verdad, con la carpeta inservible y cuatro días sin respaldo). `aLongNameInTheNextAppointment…`: nombre largo a 1280×641.
- A 1280×641 con el aviso, «Agenda de hoy» queda en 126 px (dos filas). Los altos 689 y 641 son los del encargo, no medidos en Windows.
- No probado: los dos avisos de Inicio a la vez (respaldo atrasado y documentos dañados).

**Error de prueba corregido:** la comprobación de textos recortados (`UiDriver.cut`) buscaba «…», pero JavaFX recorta con «...», así que nunca podía fallar. Con la comprobación corregida, las pantallas que la usan siguen sin recortes.

### Memoria de las pruebas

- **Causa:** `Shell.begin()` arrancaba un `Timeline` de un segundo sin fin. JavaFX retiene la animación mientras corre, y con ella la ventana y su escena. Las pruebas abren muchas ventanas en una misma JVM y cerrarlas solo las oculta. Con recolección completa y sin referencias blandas quedaban retenidos 688 MB al final; deteniendo el temporizador, 66 MB (pico 226).
- **Corrección:** el temporizador se detiene al ocultar la ventana. Se quitó `maxHeapSize = '1g'`: las pruebas usan los 512 MB por defecto de Gradle.
- Dos corridas de `check` con `Heap Max Capacity: 512M`: 279 en verde, con 4 a 6 recolecciones completas (antes unas 25). Algunas dejan hasta 494 MB y una posterior baja a 46 MB: el resto son referencias blandas que la JVM descarta cuando le falta sitio.
- La aplicación crea un solo `Shell` y termina al cerrarlo; para ella no cambia nada y `maxHeapSize` nunca le afectó (el instalador no fija límite).

## 9. Segunda prueba manual en Windows (D-045)

Resultado informado por el usuario: la nitidez mejora, el cierre con la X respalda y cierra, y la fecha escrita se normaliza.

| Punto | Cambio | Prueba |
|---|---|---|
| 1. Hora escrita | Campo de texto en «Agendar cita» y «Reprogramar» en lugar del selector. La lógica está en `TimeText` (pura) y `TimeInput` | `TimeTextTest`, `aTimeIsTyped…`, `theTimeBeingTyped…` |
| 2. Títulos en gris | Nombre de la app, encabezado, títulos de sección (`.seccion`) y de diálogo; lo demás sigue en LCD | `titlesAreSmoothedInGray…` |
| 3. Tarjetas de Inicio | Se reparten la altura de «Agenda de hoy», iguales, hasta 160 px | `theFourCardsShareTheHeightOfTheDay` (1920×1009, 1280×832, 1366×689, 1280×641) |

### Cómo se comporta el campo de hora

- Solo entran dígitos y un «:». Se inserta solo tras dos dígitos, o tras uno si no puede empezar una hora de dos (3 a 9): «930» se ve `9:30`. Se puede escribir a mano («9:5»).
- Lo que se ve es lo que se lee: «130» se ve `13:0` y vale 13:00, no 01:30. Para la 01:30 se escribe «0130» o «1:30».
- Al salir del campo o al guardar se normaliza. Fuera de 00:00–23:59 queda lo escrito, con borde rojo y «La hora va de 00:00 a 23:59.».
- ↑ suma y ↓ resta 10 minutos, sin pasar de un día a otro. Ya no hay lista de horas ni se limita a múltiplos de 10.

### En Windows

1. «Agendar cita» y «Reprogramar»: escriba 9, 930, 0930 y 9:5; pruebe ↑↓, 2500 y Enter sin salir del campo.
2. Nitidez de títulos (en gris) frente al resto (LCD), al 100 % y al 150 %.
3. Inicio maximizado y restaurado: las cuatro tarjetas iguales y alineadas con la tabla del día.

**Sin comprobar en Windows:** los tres puntos.

## 10. Fecha, listas y revisión de interfaz (D-046 y D-047)

Resultado informado por el usuario de la prueba anterior: el MSI se instala encima sin perder datos; ventana, hora, títulos, tarjetas y fecha sin salir del campo, correctos.

| Punto | Cambio | Prueba |
|---|---|---|
| A.1 Fecha | «/» automática (`DateText`, pura). La barra va tras dos dígitos, o tras uno si ya no cabe otro (día 4–9, mes 2–9). Año de 2 dígitos: 20AA en citas; en nacimiento, 19AA si AA es mayor que el año actual | `DateTextTest`, `aDateGetsItsBars…` |
| A.2 Listas | ↓ y Espacio abren; un solo punto (`Widgets.dropdown`) | `aListOpens…`, `escClosesOnly…` |
| A.3 Sexo | Botones de opción | `theSexIsChosen…` |
| B.4 Selección | Barra `primario` de 4 px en tablas, lista de pacientes y resultados de búsqueda | `whatIsSelected…`, `theListOfPatientsAndTheResults…` |
| B.5 Foco | Vuelve a lo que abrió el diálogo | `theFocusGoesBack…` |
| B.6 Confirmaciones | Pregunta y verbo; «Volver» resaltado | `aConfirmationAsks…` |
| B.7 Espera | `mm:ss` | `theWaitIsSaid…` |
| B.8 Código | Dos pasos | `theCodeIsOutOfSight…` |
| B.9 `.codigo` | `Monospaced` | la misma |
| B.10 Tarjetas | Cifra en Nunito 22 px; solo «Notas por cerrar» es botón | `onlyTheCard…`, `homeNeedsNoScrollBar…` |
| B.11 Fecha vacía | «Falta este dato.» | `anEmptyDateIsMissing…` |
| B.12 Textos | Incluidos los decididos después (abajo) | pruebas existentes actualizadas |

- **Esc y listas:** no hizo falta tocar el filtro global. La lista o el calendario abiertos son ventanas propias que reciben la tecla antes y la consumen; la prueba envía teclas reales (`Robot`), también con un calendario dentro de «Agendar cita».
- **Error corregido:** al salir de una fecha imposible (31/02), el campo se vaciaba y al guardar se decía que faltaba. Ahora conserva lo escrito.
- **Próxima cita:** la cifra grande es la hora; «con Nombre» va a 15 px en la misma línea y un nombre largo termina en «...».
- **Tarjetas:** nombre y cifra se solapan en la caja de línea para caber a 1280×641.
- **Decisiones posteriores:** vacío de la búsqueda de la Agenda («Ningún paciente con ese nombre tiene citas pendientes.»); tres vacíos en Pacientes (sin pacientes, sin coincidencias, sin archivados); el código avisa que «Al terminar esta configuración ya no se vuelve a mostrar.». Cada uno con prueba en `ControlsTest`. La corrección de la fecha imposible quedó aprobada.
- **Búsqueda de la Agenda:** mira las citas pendientes de todos los pacientes que coinciden (antes, solo de los primeros 8). Lista como máximo 8 citas, las de fecha más antigua; si hay más, lo dice en una última línea. «Sin resultados» solo cuando no hay ninguna.
- **Pacientes:** sin activos y con archivados dice «No hay pacientes activos.»; «Sin resultados.» ya no aparece.
- Textos comprobados contra el código: el respaldo incompleto sí se guarda; el atrasado sí se reintenta al cerrar; tras entrar con el código, este sigue valiendo.

### En Windows

1. Fecha: 01012027, 1/1/27, una imposible (31022027) y salir; el calendario sigue funcionando.
2. Lista de tipo de sangre y filtro de Pacientes: ↓, Espacio, Intro, Esc, F4 y Alt+↓.
3. Selección y foco: recorra las tablas; abra y cierre un diálogo con el teclado.
4. Vacíos: Pacientes sin pacientes, con una búsqueda sin coincidencias y en Archivados; búsqueda de la Agenda sin resultados, con más de 8 citas y Pacientes con todos archivados.
5. Primer arranque: los dos pasos del código. Bloqueo: equivoque la contraseña hasta la espera.

**Sin comprobar en Windows:** todo lo de esta sección.

### Segunda prueba en Windows (D-046 y D-047)

Informado por el usuario: la tabla con la barra, Espacio, las confirmaciones y la fecha 01012027, correctos.

| Punto | Cambio | Prueba |
|---|---|---|
| Marco del foco | JavaFX 27 no tiene API pública para pedir el foco como desde el teclado (`requestFocus()` no activa `:focus-visible`). Si lo último fue una tecla, `Overlay` añade la pseudoclase `foco-teclado`, con el mismo estilo; se quita al perder el foco y al primer clic | `theRingGoesBack…` |
| Fecha inexistente | «Esa fecha no existe.», solo bajo el campo. El pie no repite errores de campo en Agendar, alta ni Reprogramar; conserva el resumen del alta y lo que no es de un campo (horario ocupado) | `aDateThatDoesNotExist…`, `theFootOfTheAppointmentForm…` |
| Agendar sin búsqueda | «Escriba el nombre o el teléfono del paciente.» | `theListOfTheAppointmentForm…` |
| Elegir otro archivo | Abre en la carpeta de respaldos, OneDrive o la personal, la primera que exista | `BrowseStartTest` (el selector nativo no se prueba) |
| Código de recuperación | Volver atrás conserva el código mientras dure la configuración; solo otro al reiniciar la app. El código mostrado abre los datos con la contraseña nueva | `theCodeDoesNotChange…` |

**En Windows:**

1. Abra y cierre un diálogo con Esc, Intro y Espacio: debe verse el marco; con clic, no.
2. 31022027 en el alta, Agendar y Reprogramar: un solo mensaje, bajo el campo.
3. En el primer arranque, «Elegir otro archivo…» (con y sin la carpeta `Sayab Respaldos`).
4. En el código, «Atrás» dos veces y continuar: mismo código. Después, entre con él desde «¿Olvidó su contraseña?».

**Sin comprobar en Windows:** todo lo de este apartado.

**Decisiones posteriores:** aprobadas la carpeta inicial de «Elegir otro archivo…» (la que la usuaria elige está dentro de la base cifrada y no se puede leer antes de restaurar) y «Complete los datos marcados en rojo.» en el alta. En Agendar, una búsqueda sin coincidencias dice «Ningún paciente coincide con la búsqueda. Elija «Paciente nuevo» para registrarlo.» (`theListOfTheAppointmentForm…`). La prueba del código conservado cambia la contraseña al volver atrás: abren la nueva y el código; la anterior, no.

En Windows: en Agendar, busque un nombre que no exista.

### Tercera prueba en Windows y últimos ajustes

Informado por el usuario: correctos el marco del foco, «Esa fecha no existe.», la lista de Agendar vacía y sin coincidencias, la carpeta inicial del selector y el código conservado. Con esto quedan probadas en Windows las cinco correcciones del apartado anterior.

| Punto | Cambio | Prueba |
|---|---|---|
| Búsqueda de Agendar con un archivado | «<Nombre> está archivado. Desarchívelo en Pacientes para agendarle una cita.» | `aSearchThatMatchesOneArchivedPatient…` |
| Con varios archivados | «Hay pacientes archivados con ese nombre. Desarchive el que busca en Pacientes para agendarle una cita.» | `…SeveralArchivedPatients…` |
| Sin nadie, activo ni archivado | Invita a usar «Paciente nuevo» | `…NobodyAtAll…` |
| «Elija un paciente de la lista.» | Desaparece al escribir en la búsqueda o al elegir | `theWantOfAPatientGoesAway…` |

Los archivados solo se consultan cuando no hay ningún activo que coincida.

**Sin comprobar en Windows:** los cuatro puntos de este apartado. En Agendar: busque un paciente archivado, dos con el mismo apellido archivados y uno que no exista; pulse «Agendar» sin elegir y escriba.
