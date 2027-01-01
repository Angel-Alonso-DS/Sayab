# Sayab — instrucciones para Claude Code

Sayab es una aplicación de escritorio para el consultorio de **una sola médica, en una sola computadora con Windows 11**, que funciona sin Internet. Gestiona pacientes, historia clínica (antecedentes), notas, antecedentes, agenda, documentos (PDF e imágenes) y respaldos cifrados. Se trabaja en español; los identificadores y los comentarios del código van en inglés. El desarrollo se hace en NixOS; el instalador de Windows lo genera GitHub Actions.

## Fuentes de verdad

- `docs/ESPECIFICACION_FUNCIONAL_MVP.md` (v0.4): requisitos RQ-nn y RNF-nn. **Aprobados:** RQ-01 a RQ-28, RQ-15b, RQ-32, RQ-33, RQ-35, RQ-36, RQ-41 y RQ-43. El resto sigue «Propuesto». Se implementan solo los que pida el hito en curso.
- `docs/GUIA_VISUAL.md`: paleta, forma y composición. Es la autoridad visual (diseño oficial de Kanara).
- `db/esquema_v3.sql` más `db/migracion_v4.sql`, `db/migracion_v5.sql` y `db/migracion_v6.sql` (desde P5): esquema vigente (v6). El v3 y las migraciones publicadas ya no se editan. `db/esquema_kanara_v2.sql` y `docs/COTEJO_ESQUEMA_KANARA_V2.md` quedan como referencia y no se modifican.
- `docs/DEFINICION_FUNCIONAL_BASE.md`: pantallas, glosario y flujos F-01 a F-04.
- `docs/RECOMENDACION_STACK.md`: motivo del stack y criterios de la prueba de concepto. La prueba de concepto (P0) está en la rama `poc-javafx`, que es solo referencia.
- El diseño, el alcance y las decisiones se aprueban en la conversación de orquestación (fuera de este repositorio). Aquí solo se implementa lo aprobado.
- Referencias visuales locales (no se publican, ver `.gitignore`): `.local/referencias/diseno_oficial*.png`. Sus nombres y datos son de ejemplo; en Sayab el producto se llama «Sayab».
- Hito en curso: `docs/hitos/P6B-ALINEACION-VISUAL.md`. La estructura de la interfaz está en `docs/DISENO_INTERFAZ.md`; el detalle visual de P6b, en `docs/DISENO_VISUAL.md`.
- Alcance (U-A aprobada): una usuaria, un equipo. Sin multiusuario, roles avanzados, servidor ni sincronización.

## Restricciones del usuario (obligatorias)

- Sin push, sin cambios en GitHub (ajustes, workflows remotos, issues) y sin modificar archivos fuera de este repositorio sin autorización expresa en cada caso.
- **Este repositorio es público.** Nunca datos reales de pacientes ni datos que identifiquen a la doctora o a su consultorio. Solo datos ficticios evidentes.
- No inventar requisitos ni criterios; no presentar como verificado lo que no lo está. Separar hechos, supuestos y dudas.
- Una recomendación no es una decisión aprobada. Si algo cambia el alcance, parar y preguntar.
- Una tarea a la vez. No generar código, archivos ni documentación que el hito en curso no pida.
- Respuestas claras, técnicas y concisas.

## Reglas clínicas que el código nunca rompe

- Una nota **cerrada no se modifica ni se borra** (triggers del esquema; RQ-10). Solo admite anulación con motivo. Las correcciones son **notas aclaratorias** nuevas, también inmutables al cerrarse (RQ-13).
- **Nada clínico se borra físicamente** desde la aplicación: se archiva o se marca como inactivo (RNF-04).
- **Ningún dato clínico** en logs, mensajes de error, archivos temporales ni en `registro_actividad.detalle` (RNF-03).
- **Ningún respaldo sale de la computadora sin cifrar** (RQ-35).
- Dos citas no canceladas nunca se enciman (RQ-25).
- La aplicación funciona sin Internet (RNF-01).

## Flujo de trabajo

- Ramas (D-022): `main` solo con lo aprobado y cerrado; `dev` de integración; una rama `hito/...` por hito, que sale de `dev` y vuelve por PR. `poc-javafx` no se modifica ni se fusiona. Commits pequeños; el usuario decide cuándo se publica. Claude Code no hace push ni abre PR.
- Al cerrar un hito: compilación y pruebas en verde (`nix develop -c ./gradlew check`) y un informe en `docs/hitos/` con los criterios cumplidos, las evidencias (comandos y salidas), los supuestos verificados y lo pendiente.
- Criterios con método: **T** prueba automatizada · **P** prueba manual del usuario · **M** medición · **I** inspección. Las pruebas P y M en Windows 11 las hace el usuario: dejar los pasos exactos.
- Si una herramienta o dependencia no funciona tras dos intentos razonables, parar y documentar el bloqueo. No improvisar alternativas fuera del stack sin aprobación.

## Stack

Java 25 · JavaFX · AtlantaFX · `io.github.willena:sqlite-jdbc` (SQLite cifrado) · JUnit 5 · Gradle con **un solo módulo** · `flake.nix` con devShell · pruebas en GitHub Actions (`windows-latest`).
**Interfaz (D-031):** JavaFX, con un componente de agenda propio en lugar de CalendarFX. Desde P6: `org.openjfx:javafx-base`, `javafx-graphics` y `javafx-controls` 27.0.1.1, y `io.github.mkpaz:atlantafx-base` 3.0.0; `javafx-swing` 27.0.1.1 solo en pruebas, para las capturas. Tipografía: **Nunito** en títulos y marca, **Baloo 2** en lo demás, empaquetadas como archivos estáticos (`docs/ORIGEN.md`). Las vistas se escriben en Java (sin FXML) y ningún acceso a la base o al disco ocurre en el hilo de interfaz. `./gradlew run` abre la aplicación con datos en `build/dev-data`; `./gradlew screenshots` genera las capturas; `-Pprototype=true` compila el prototipo (datos aparte y franja de aviso).
