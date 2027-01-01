# P6b — Plan (aprobado por adelantado, D-041)

Rama `hito/p6b-alineacion-visual`, desde `hito/p6-interfaz-base`. Se ejecuta sin esperar respuesta; lo que requiera una decisión se anota como «Pendiente» en `P6B-INFORME.md`.

## 1. Preguntas que pide el hito

- **Fuentes:** debían venir en `~/kit_p6b/fuentes/` con su licencia, pero **la carpeta no existe** y no hay red. Queda «Pendiente». Se prepara la carga: `Fonts` lee de `src/main/resources/fonts/` los archivos `Nunito-Bold`, `Nunito-ExtraBold`, `Baloo2-Regular`, `Baloo2-Medium` y `Baloo2-Bold` (`.ttf`); si faltan, se usa la fuente del sistema y en Linux se mantiene DejaVu Sans. No se sustituyen por otra fuente ni por otra procedencia.
- **Carga en JavaFX:** `Font.loadFont` sobre el recurso, antes de crear la escena; la hoja CSS nombra las familias.
- **Íconos:** trazos de Material Icons (Apache 2.0) como `SVGPath`, escritos en el código. No hay copia local ni red: **se transcriben de memoria** y quedan por cotejar.
- **Panel derecho de la agenda:** se reutilizan `AgendaModel` (ancla, semana o día, carga), `AgendaLayout`, `DetailModel` y `StatusStyle`. El minicalendario, «Citas de hoy» y la búsqueda son nuevos.

## 2. Choques y cómo se resuelven

| Choque | Resolución |
|---|---|
| Corrección 3 (`dd/MM/yyyy`) contra D-038 y el diseño §2.2 (`10/AGO/2026`) | Gana la corrección del hito, que es posterior, salió de la prueba manual y dice «todas». Queda señalada para confirmar |
| §3 (entradas desactivadas `#8A8C94`, 3.2:1) contra P6b-02 (4.5:1) | Se aplica el diseño: WCAG exime los controles inactivos. La prueba les exige 3:1. Por confirmar |
| §6 «un formulario con cambios pregunta» y el detalle de cita, que reprograma | El detalle se cierra con Esc o clic fuera; si se cambió la fecha u hora sin reprogramar, pregunta |
| «Citas de hoy» del diseño (4 con 5 filas, una cancelada) | La tarjeta no cuenta las canceladas; la tabla las muestra |
| «Última cita» para «Últimos pacientes» | Cuenta las citas ya ocurridas y no canceladas, y el alta; se excluyen los archivados |

## 3. Bloques

Cada uno termina con `clean check` en verde y una instantánea para su commit.

- **(a) Fuentes, tokens y estructura:** `Fonts`, `sayab.css` con los tokens de §2, sin tarjetas blancas ni sombras, menú con íconos, encabezado, contenedor principal, foco visible y prueba de contraste (P6b-02).
- **(b) Correcciones y ventanas emergentes:** las 7 correcciones (la 7 es la columna de hoy y la línea de la hora), Esc y clic fuera según la regla, fundido de 120 ms.
- **(c) Pacientes e Inicio:** totales, Activos/Archivados, páginas numeradas, Edad, Última consulta, «+ Agendar cita»; tabla de hoy, cuatro tarjetas, últimos pacientes y franja de avisos.
- **(d) Agenda:** botones de píldora, panel derecho, búsqueda con resaltado y adaptación al ancho.
- **Cierre:** capturas a 1280×832 y 1280×672, informe y script de commits (uno por bloque y uno para el informe).

## 4. Límites

Sin dependencias, cambios de esquema, push ni red. No se tocan `dev`, `main` ni `poc-javafx`. Las imágenes del diseño oficial no se publican: el informe las cita por su ruta local.
