# P6b — Informe

Rama `hito/p6b-alineacion-visual`, desde `hito/p6-interfaz-base`. Plan en `P6B-PLAN.md` (aprobado por adelantado, D-041). **Estado: implementado y con pruebas en verde en Linux, salvo las fuentes del diseño. Sin ejecutar en Windows.** Sin push, dependencias nuevas, cambios de esquema ni red.

## 1. Pendiente

### Bloqueado

- **Fuentes Nunito y Baloo 2 (P6b-01).** `~/kit_p6b/fuentes/` no existe: el kit solo traía los dos documentos. No se tomaron de otra procedencia. Para cerrarlo:
  1. poner en `src/main/resources/fonts/` `Nunito-Bold.ttf`, `Nunito-ExtraBold.ttf`, `Baloo2-Regular.ttf`, `Baloo2-Medium.ttf`, `Baloo2-Bold.ttf` (estáticos) y sus licencias OFL, anotando versión o commit de origen;
  2. comprobar los nombres de familia que registra JavaFX: `sayab.css` supone «Nunito», «Nunito ExtraBold», «Baloo 2» y «Baloo 2 Medium»;
  3. si la negrita se ve bien en Linux, borrar `sayab-linux.css`.

  Mientras tanto se usa la fuente del sistema (DejaVu Sans en Linux). `FontsTest` aparece como **omitida**.

### Decisiones para confirmar

1. **Formato de fecha.** La corrección 3 pide `dd/MM/yyyy`; D-038 y el diseño §2.2 dicen `10/AGO/2026`. Apliqué la corrección por ser posterior y decir «todas». Volver atrás es cambiar `Formats.date`.
2. **Nombres en la vista Semana.** La hora y el nombre van en una línea con «…» (corrección 5), pero con 7 columnas caben unos 12 caracteres: se lee «09:00 E…». El diseño oficial muestra solo el nombre de pila. Opciones: nombre de pila sin hora, dos líneas, o dejarlo así.
3. **Contraste de las entradas desactivadas.** El diseño fija `#8A8C94` (3.2:1) y P6b-02 pide 4.5:1 a todos los textos. Apliqué el diseño (WCAG exime los controles inactivos) y la prueba les exige 3:1.
4. **«Citas de hoy»** no cuenta las canceladas (la tabla sí las muestra). **«Últimos pacientes»** usa el alta o la última cita ya ocurrida y no cancelada, y excluye archivados.
5. **`CLAUDE.md` y `GUIA_VISUAL.md`** siguen señalando P6 y la tipografía anterior; no los cambié porque el hito no lo pide.

### Sin verificar

- **Íconos:** los trazos de Material Icons (Apache 2.0) se transcribieron **de memoria**, sin copia local para cotejarlos. Falta compararlos con el original e incluir el texto de la licencia.
- **Anillo de foco de teclado:** está en la hoja de estilo, pero ninguna prueba ni captura lo muestra. Revisar con Tab.
- **Fundido de 120 ms** y reducción de movimiento (`Platform.getPreferences().isReducedMotion()`): sin comprobar en pantalla.
- **Windows** (P6b-11 y P6b-12).

### Observado y no cambiado

- A 1200 px de ancho, «+ Agendar cita» de la Agenda pasa a una segunda línea.
- La pantalla de **bloqueo** sigue mostrando el mensaje fijo de espera: la corrección 6 nombra solo «Entrar» y «Recuperar el acceso».

## 2. Hecho

- **(a)** Carga de fuentes, tokens de §2, sin tarjetas blancas ni sombras (salvo la del botón principal), menú sobre marfil con íconos y dos grupos, encabezado, contenedor principal, foco visible, prueba de contraste.
- **(b)** Las 7 correcciones. Esc y clic fuera cierran avisos y detalle; un formulario con cambios pregunta; las confirmaciones solo se cierran con sus botones, con «Volver» destacado. Fundido de los diálogos. Campos obligatorios marcados y errores que nombran solo lo que falta (también en agendar, datos de la médica y restaurar).
- **(c)** Inicio con «Agenda de hoy», las cuatro tarjetas, «Últimos pacientes» y avisos con «Entendido». Pacientes con totales, filtro Activos/Archivados, páginas numeradas, Edad, Última consulta y «+ Agendar cita». Consulta nueva `Patients.recent`.
- **(d)** Agenda con botones de píldora, panel derecho (minicalendario, «Ver esta semana», «Citas de hoy»), búsqueda con resaltado, columna de hoy, línea de la hora y panel que se estrecha o pasa abajo según el ancho. Los bloques se abren también con el teclado (Enter).

## 3. Criterios

| ID | Estado | Evidencia |
|---|---|---|
| P6b-01 | **Pendiente** | Sin archivos de fuente |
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
| 3. `dd/mm/aaaa` | Mismas pruebas, capturas `07b` y `08` |
| 4. «La contraseña cumple los requisitos.» | `AccessCycleTest.p602*` |
| 5. Bloque en una línea con «…» | Capturas `09` y `09b` |
| 6. Espera por intentos | `p604*`, `p6b08WhileAskedToWait…`, captura `15` |
| 7. Columna de hoy y línea de la hora | `p6b06TodayAndTheTime…`, captura `09` |

## 4. Evidencias

```
nix develop -c ./gradlew clean check screenshots     BUILD SUCCESSFUL
247 pruebas, 0 fallas, 1 omitida (FontsTest)
```

## 5. Capturas

En `capturas-p6b/`, con datos ficticios, a 1280×832 y 1280×672. Las del diseño oficial **no se publican**; están en la copia local.

| Pantalla | Sayab | Diseño oficial (local) |
|---|---|---|
| Inicio | ![Inicio](capturas-p6b/05-inicio-1280x832.png) | `.local/referencias/diseno_oficial_1x.png`, arriba a la izquierda |
| Pacientes | ![Pacientes](capturas-p6b/06-pacientes-1280x832.png) | la misma imagen, arriba a la derecha |
| Agenda | ![Agenda](capturas-p6b/09-agenda-semana-1280x832.png) | la misma imagen, abajo |

### Diferencias que quedan

| Diferencia | Motivo |
|---|---|
| Fuentes | Pendiente (§1) |
| Bloques y estados con color, no grises | U-UI-2 |
| Fechas `dd/mm/aaaa` | Decisión 1 |
| Sin «Filtro» en Agenda; en Pacientes es Activos/Archivados | Diseño §4, F2-P9 |
| Sin «+ Nueva consulta»; «Última consulta» con «—» | P7 |
| Cuarta tarjeta «Notas por cerrar» | U-VIS-2 |
| Rango de fechas en la barra de la Agenda, no el mes | Diseño §4.3 |
| Tablas sin líneas verticales | Diseño §1 y §5: filas separadas por líneas |
| «Apellidos, Nombre» y horas «09:00» | Se conserva lo de P6 |
| Día elegido en azul; campos con borde más oscuro | Diseño §2.1, U-VIS-3 |
| «Sayab» y «Cerrar sesión» | El diseño usa otro nombre y repite «Configuración» |

## 6. Pruebas manuales en Windows 11 (P6b-12)

Con el artefacto del prototipo y **solo datos ficticios**. Además de la lista de `P6-INFORME.md` §6 (las fechas ahora se ven como `dd/mm/aaaa` y los botones dicen «+ Nuevo paciente» y «Guardar paciente»):

1. Recorra Inicio, Pacientes y Agenda junto al diseño. Los íconos deben reconocerse.
2. Escriba a mano la fecha de nacimiento y pulse «Guardar paciente» sin salir del campo.
3. Guarde un alta vacía: cada campo que falta se marca en rojo.
4. En un detalle de cita y en un aviso, pruebe Esc y un clic fuera. En «Agendar cita», escriba algo antes: debe preguntar. En «Archivar», ni Esc ni el clic fuera deben cerrar.
5. Recorra una pantalla solo con Tab: el foco se ve en todo.
6. En la Agenda, use el minicalendario, la búsqueda y «Ver esta semana».
7. Active «reducir movimiento» en Windows: los diálogos aparecen sin fundido.
8. Lo que faltó en P6: bloqueo a los 10 minutos, cierre con la X y escala de 150 %.
