# Diseño de la interfaz (JavaFX)

**Versión:** 0.2 · **Fecha:** 30-dic-2026 · **Cambios:** U-UI-1 a U-UI-4 aprobadas (D-038).
**Base:**
- D-031: JavaFX con agenda propia;
- D-003: el diseño oficial es la autoridad visual;
- `GUIA_VISUAL_PRELIMINAR.md`: los colores del diseño oficial, vía la guía visual;
- `DEFINICION_FUNCIONAL_BASE.md`: pantallas P-01 a P-21;
- la especificación v0.5;
- los hallazgos de P0 (D-030);
- las capas sin interfaz de P1 a P5.

**Estado:** U-UI-1 a U-UI-4 **Aprobadas** (D-038).

## 1. Restricciones, hechos y supuestos

| Tipo | Contenido |
|---|---|
| Dato confirmado | Windows 11; la doctora trabaja sola y deja el programa abierto. Medido en P0: 180 MB y sin parpadeo en Windows. Cabe a 1366×768 al 100 %. |
| Dato confirmado | Las capas sin interfaz ya existen: `security` (acceso, bloqueo), `clinic` (pacientes, citas, notas, antecedentes), `backup` y `documents`. Todas son síncronas y algunas tardan segundos (respaldo, comprobación de documentos). |
| Restricción | Nada de la base ni del disco corre en el hilo de JavaFX. Ningún dato clínico en logs ni en mensajes. Con la pantalla bloqueada no se ve nada del expediente. |
| Restricción | Sin dependencias nuevas fuera de JavaFX y AtlantaFX (ya usadas en P0) sin aprobación. |
| Desconocido | La resolución y la escala del equipo de la doctora. El horario de su consulta. Sus respuestas a V3-1 a V3-5. |
| Desconocido | La tipografía del diseño oficial (está convertida a trazos). |

## 2. Arquitectura

- **Vistas en código Java, sin FXML.** Un solo lenguaje y comprobación del compilador, igual que en P0.
- **Una clase de estado por pantalla** («modelo de vista», con propiedades de JavaFX) entre la vista y los servicios. La lógica de pantalla se prueba con JUnit sin abrir ventanas.
- **Un único hilo de trabajo** para la base, el respaldo y los documentos. Hay una sola conexión, así que no hace falta más. Los resultados vuelven a JavaFX con `Platform.runLater`. Mientras una operación tarda, la vista muestra un indicador y desactiva sus acciones.
- **Errores:** los mensajes fijos de las capas (`ClinicException`, `AccessException`, `BackupException`, `DocumentException`) se muestran en un aviso con el estilo de la guía. Nunca se muestra una traza.
- **Zona horaria:** `Clock.systemDefaultZone()`; las fechas de registro llegan como `Instant` y se muestran en hora local.
- **Paquetes:** `app.sayab.ui` (arranque y navegación), `ui.access`, `ui.patients`, `ui.agenda` (componente propio), `ui.common` (controles y estilo).
- **Arranque y empaquetado:** vuelve el workflow `windows-package` de P0 (MSI y app-image, aún sin firma) y una tarea `run` con `SAYAB_HOME=build/dev-data`.

## 3. Ciclo de la sesión

1. **Arranque:** `Restore.recoverInterrupted()`.
   - Si no hay instalación → **Primer arranque**.
   - Si la hay → **Inicio de sesión**.
2. **Primer arranque (P-02):** «Empezar desde cero» o «Restaurar un respaldo».
   - **Desde cero:**
     1. nombre y cédula;
     2. usuario y contraseña, con la política explicada mientras se escribe;
     3. **código de recuperación**: se muestra y se confirma tecleando dos grupos;
     4. carpeta de respaldo, proponiendo `%OneDrive%\Sayab Respaldos`;
     5. listo.
   - **Restaurar:** se elige el archivo (se propone el más reciente de OneDrive), se escribe la contraseña de ese respaldo o el código, y se entra.
3. **Inicio de sesión (P-01):**
   - el usuario aparece ya escrito; ella teclea la contraseña;
   - «¿Olvidó su contraseña?» lleva al código de recuperación y a una contraseña nueva, y después **sugiere generar un código nuevo**;
   - durante la espera tras varios intentos fallidos, se muestra cuánto falta.
4. **Al entrar:** se mueven los huérfanos a la cuarentena. En segundo plano se calculan los avisos: respaldo atrasado y documentos faltantes o dañados.
5. **Bloqueo:**
   - a los **10 minutos** sin teclado ni ratón (U-C4-4, por confirmar en V3-3);
   - la ventana **sustituye** todo el contenido por la pantalla de bloqueo; no lo tapa ni lo difumina, así que no se ve nada del expediente;
   - lo que estaba escrito se conserva en memoria;
   - si ese día no hay respaldo, el primer bloqueo lo hace en segundo plano.
6. **Cierre:**
   - si hay un borrador abierto, se guarda;
   - se hace el respaldo con una ventana de progreso;
   - si falla, se avisa y se puede cerrar igual.

## 4. Pantallas por hito

| Hito | Pantallas | Para qué |
|---|---|---|
| **P6 — Base, acceso y agenda** (prototipo del Formulario 3) | Estructura (menú lateral y encabezado), P-02, P-01, bloqueo, P-03 Inicio (citas de hoy, notas por cerrar y avisos), P-04 Pacientes (búsqueda y lista, sin filtros), P-06 Registrar paciente (incompleto o completo), P-08 Ficha resumen, P-16 Agenda semana y día, P-17 Agendar, P-18 Detalle de cita con reprogramar, cancelar, «no se presentó» y realizada | Que la doctora pruebe la agenda y el alta, y conteste V3-1 a V3-6 sobre algo real |
| P7 — Expediente clínico | P-09 Notas (borrador, cierre, aclaración, anulación, descarte), P-14 y P-15, P-10 y P-12 Antecedentes (incluido gineco y tamizajes), P-11 y P-13 Documentos con visor de PDF e imágenes, P-07 Editar paciente | El núcleo clínico |
| P8 — Perfil y respaldo | P-19 Perfil (contraseña, regenerar el código), P-20 Respaldos (carpeta, respaldo manual, estado y avisos), restaurar en la misma computadora, confirmar un documento perdido (D-037) | Mantenimiento |
| P9 — Instalador | MSI con asistente y acceso directo, **firma de código**, actualización sin perder datos | Entrega |

## 5. Agenda propia (P-16 a P-18)

- **Componente propio** en `ui.agenda`: una rejilla de horas, con columnas de día en la vista Semana y una sola columna en la vista Día. Cada cita es un bloque cuya altura corresponde a su duración (50 min).
- **Horario visible:** de 7:00 a 20:00. Al abrir, se desplaza a la hora actual o a la primera cita. El horario de la doctora se confirma en V3-6.
- **Interacción:**
  - clic en una cita → detalle (P-18);
  - clic en un hueco libre → «Agendar» con esa fecha y hora (redondeada a 10 minutos);
  - **sin arrastrar** ni otros gestos que cambien una cita;
  - un horario ocupado se avisa con el mensaje de la capa de datos (RQ-25).
- **Estados de cita:** se distinguen por color **y** por algo más que el color (tachado, borde), con contraste AA (U-UI-2).
- **Rendimiento:** solo se dibuja la semana visible.

## 6. Estilo

- **Paleta de la guía** como variables de CSS (ya probadas en P0), con los ajustes de contraste de U-UI-2.
- **Forma:** radios de 13–14 px en controles y 23 px en tarjetas, bordes de 2 px, menú lateral, título a la izquierda y nombre a la derecha (guía §Forma y §Composición).
- **Tipografía (U-UI-3):** la fuente «System» del sistema, que en Windows es Segoe UI. En Linux se usa DejaVu Sans, como en P0, porque JavaFX no dibuja la negrita con las fuentes variables de NixOS.
- **Tamaño de ventana:** se diseña para 1280×832, como el lienzo de la guía. El mínimo es 1280×720 lógicos: caben 1366×768 al 100 % y 1920×1080 al 125 %. A 1366×768 al 125 % (1093×614 lógicos) no cabe, y Sayab lo avisa.
- **Formatos:** fechas como `25/DIC/2026`, horas de 24 h y textos en español.

## 7. Pruebas

- **Modelos de vista:** JUnit, sin ventanas (navegación, validaciones, estados, bloqueo con `Clock`).
- **Componente de agenda:** pruebas de geometría (posición y altura de cada bloque, citas que se tocan, cambio de semana) sin dibujar.
- **Capturas:** la tarea de capturas de P0 recorre las pantallas con datos de prueba, para revisarlas a mano y para el informe.
- **Pruebas que manejan la interfaz** (TestFX y Monocle): no por ahora, porque añaden dependencias (U-UI-4).
- **Prueba manual en Windows** de cada hito, con la lista del informe.

## 8. Decisiones del usuario

| ID | Decisión | Recomendación |
|---|---|---|
| U-UI-1 | Reparto en hitos y alcance de P6 | Como en §4: P6 es el prototipo para la doctora |
| U-UI-2 | Colores de estado (ajustan la guía, D-003) | Ver tabla siguiente |
| U-UI-3 | Tipografía | «System» (Segoe UI en Windows), sin fuentes empaquetadas |
| U-UI-4 | Pruebas que manejan la interfaz | No por ahora: modelos de vista, geometría y capturas |

**U-UI-2 — Estados de cita.** Se oscurecen dos colores de la guía porque no alcanzan el contraste AA (4.5:1). Los contrastes están calculados.

| Estado | Bloque en la agenda | Etiqueta en tablas |
|---|---|---|
| Pendiente | Fondo `#24718F` (acento), texto blanco, **5.5:1** | Texto `#7A6418` (la guía usa `#A78C2A`, que da 3.1:1) |
| Realizada | Fondo `#2E7A1E`, texto blanco, **5.4:1** (la guía usa `#3B8F24`, que da 4.1:1) | Texto `#2E7A1E` |
| Cancelada | Fondo `#E9E4DA`, borde discontinuo `#B6B1AA`, texto `#22232A` **tachado**, 12.4:1 | Texto `#5A5C66` tachado |
| No se presentó | Fondo `#B6B1AA`, texto `#22232A`, 7.4:1, con un ícono | Texto `#22232A` con ícono |

Hoy, en P0, el texto de las citas es blanco sobre `#B6B1AA` (2.1:1) y «Cancelada» no se distingue.

## 9. Preguntas para la doctora (Formulario 3, con el prototipo)

- V3-1 a V3-5 (ya registradas).
- **V3-6:** ¿en qué horario atiende (hora de inicio y de fin, y qué días)?
- **Dato técnico:** resolución y escala de su pantalla (Configuración → Pantalla). Se obtiene con una captura por Asistencia rápida.
