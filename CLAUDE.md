# Sayab — instrucciones para Claude Code

Sayab es una aplicación de escritorio para el consultorio de **una sola médica, en una sola computadora con Windows 11**, que funciona sin Internet. Gestiona pacientes, historia clínica, notas de evolución, antecedentes, agenda, documentos (PDF e imágenes) y respaldos cifrados. Se trabaja en español; los identificadores y los comentarios del código van en inglés. El desarrollo se hace en NixOS; el instalador de Windows lo genera GitHub Actions.

## Fuentes de verdad

- `docs/ESPECIFICACION_FUNCIONAL_MVP.md`: requisitos RQ-nn y RNF-nn. **Todos siguen en estado «Propuesto»**, porque el usuario aún no confirma su redacción. Se implementan solo los que pida el hito en curso.
- `docs/GUIA_VISUAL.md`: paleta, forma y composición. Es la autoridad visual (diseño oficial de Kanara).
- `db/esquema_kanara_v2.sql` y `docs/COTEJO_ESQUEMA_KANARA_V2.md`: esquema base y sus diferencias conocidas con la especificación.
- `docs/DEFINICION_FUNCIONAL_BASE.md`: pantallas, glosario y flujos F-01 a F-04.
- `docs/RECOMENDACION_STACK.md`: motivo del stack y criterios de la prueba de concepto.
- El diseño, el alcance y las decisiones se aprueban en la conversación de orquestación (fuera de este repositorio). Aquí solo se implementa lo aprobado.
- Referencias visuales locales (no se publican, ver `.gitignore`): `.local/referencias/diseno_oficial*.png`. Sus nombres y datos son de ejemplo; en Sayab el producto se llama «Sayab».
- Hito en curso: `docs/hitos/P0-POC-JAVAFX.md`.

## Restricciones del usuario (obligatorias)

- Sin push, sin cambios en GitHub (ajustes, workflows remotos, issues) y sin modificar archivos fuera de este repositorio sin autorización expresa en cada caso.
- **Este repositorio es público.** Nunca datos reales de pacientes ni datos que identifiquen a la doctora o a su consultorio. Solo datos ficticios evidentes.
- No inventar requisitos ni criterios; no presentar como verificado lo que no lo está. Separar hechos, supuestos y dudas.
- Una recomendación no es una decisión aprobada. Si algo cambia el alcance, parar y preguntar.
- Una tarea a la vez. No generar código, archivos ni documentación que el hito en curso no pida.
- Respuestas claras, técnicas y concisas.

## Reglas clínicas que el código nunca rompe

- Una consulta o nota **cerrada no se modifica ni se borra** (triggers del esquema; RQ-10). Las correcciones son registros nuevos.
- **Nada clínico se borra físicamente** desde la aplicación: se archiva o se marca como inactivo (RNF-04).
- **Ningún dato clínico** en logs, mensajes de error, archivos temporales ni en `registro_actividad.detalle` (RNF-03).
- **Ningún respaldo sale de la computadora sin cifrar** (RQ-35).
- La aplicación funciona sin Internet (RNF-01).

## Flujo de trabajo

- Un hito por rama local (`poc-javafx`, …). Commits pequeños; el usuario decide cuándo se publica. Claude Code no hace push ni abre PR.
- Al cerrar un hito: compilación y pruebas en verde (`nix develop -c ./gradlew check`) y un informe en `docs/hitos/` con los criterios cumplidos, las evidencias (comandos y salidas), los supuestos verificados y lo pendiente.
- Criterios con método: **T** prueba automatizada · **P** prueba manual del usuario · **M** medición · **I** inspección. Las pruebas P y M en Windows 11 las hace el usuario: dejar los pasos exactos.
- Si una herramienta o dependencia no funciona tras dos intentos razonables, parar y documentar el bloqueo. No improvisar alternativas fuera del stack sin aprobación.

## Stack (prueba de concepto, no definitivo)

Java 25 · JavaFX 27 · AtlantaFX 3 · CalendarFX · `io.github.willena:sqlite-jdbc` (SQLite cifrado) · Apache PDFBox · JUnit 5 · Gradle con **un solo módulo** · `flake.nix` con devShell · jpackage en GitHub Actions (`windows-latest`). Las versiones exactas se fijan en la prueba y se documentan. Si una versión no existe o no es compatible, se usa la más cercana compatible y se documenta el motivo.
