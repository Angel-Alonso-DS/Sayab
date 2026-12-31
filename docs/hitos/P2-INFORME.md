# Informe de cierre — Hito P2, capa de datos en Java

**Rama:** `hito/p2-capa-datos` (desde `dev`, `3e5a80c`) · **Fecha:** 24-dic-2026
**Plan aprobado:** D-028. `db/esquema_v3.sql` no cambió y no hay dependencias nuevas.

## Resultado

`nix develop -c ./gradlew clean check`: `BUILD SUCCESSFUL`, **106 pruebas, 0 fallos, 0 omitidas** (65 anteriores y 41 de P2). Solo en NixOS; en Windows está pendiente (P2-11).

## Criterios

| ID | Estado | Evidencia |
|---|---|---|
| P2-01 | Cumplido | `PatientsTest.p201*`, `AppointmentsTest.p201ArchivingCancelsPendingAppointmentsOnlyIfAsked` |
| P2-02 | Cumplido | `PatientsTest.p202*` |
| P2-03 | Cumplido | `AppointmentsTest.p203*` |
| P2-04 | Cumplido | `NotesTest.p204*` |
| P2-05 | Cumplido | `NoteHashTest` |
| P2-06 | Cumplido | `NotesTest.p206Addenda`, `p206ArchivedPatientsCanStillGetAddenda`, `NoteHashTest.p205AlteringAnAddendumFailsItsVerification` |
| P2-07 | Cumplido | `HistoryTest.p207*` |
| P2-08 | Cumplido | `HistoryTest.p208BodyMassIndex` |
| P2-09 | Cumplido | `CrossCuttingTest.p209*` |
| P2-10 | Cumplido | `CrossCuttingTest.p210NoClinicalTextInExceptionsMessagesOrLogs` |
| P2-11 | **Pendiente (usuario)** | Ver «Pasos para P2-11» |
| P2-12 | Cumplido | Tabla siguiente |

## Trazabilidad RQ → operación → prueba

Las operaciones son de `app.sayab.clinic`. Solo se cubre la parte de datos: las pantallas quedan para el hito de interfaz.

| RQ | Operación | Prueba |
|---|---|---|
| 01 | `Patients.create`, `complete` | `p201CreateIncompleteThenComplete`, `p201MandatoryDataAreRequired`, `p201CurpIsUnique` |
| 02 | `Patients.createIncomplete`, `Appointments.scheduleWithNewPatient` | `p203ScheduleWithNewPatient`, `p204ClosingNeedsContentAndCompleteRegistration` |
| 03 | `Patients.update` | `p201EditingLogsOneRowPerChangedFieldWithoutValues` |
| 04 | `Patients.search`, `counts` | `p202PartialSearchIgnoresCaseAndAccents`, `p202FilterCountsAndStablePages` |
| 05 | `Patients.archive`, `unarchive` | `p201ArchiveAndUnarchiveReturnToThePreviousState` |
| 06 | `Patients.Saved.possibleDuplicates` | `p201DuplicatesAreReportedNotPrevented` |
| 07 | `Patients.find`, `History`, `Notes.ofPatient` (sin documentos) | `p204DraftCloseDiscardAnnulAndList` |
| 08 | `History` | `p207*` |
| 09 | `Notes.saveDraft` | `p204DraftCloseDiscardAnnulAndList` |
| 10 | `Notes.close`, `verify` | `NoteHashTest`, `p204DraftCloseDiscardAnnulAndList` |
| 11 | `Notes.pendingToClose` | `p204PendingToClose` |
| 12 | `Notes.close` (copia del firmante), `Profile` | `p204DraftCloseDiscardAnnulAndList`, `profileAndSettings` |
| 13 | `Notes.createAddendum`…`closeAddendum`, `annul` | `p206Addenda`, `p206ArchivedPatientsCanStillGetAddenda`, `p204DraftCloseDiscardAnnulAndList` |
| 14 | `Notes.saveVitals`, `Notes.Vitals.bmi` | `p208BodyMassIndex`, `p204DraftCloseDiscardAnnulAndList` |
| 15, 15b, 16 | `History.antecedents`, `allergies`; grupo sanguíneo en `Patients` | `p207Antecedents`, `p207Allergies` |
| 17 | `History.saveGynecology`, `currentGynecology`, `gynecologyHistory` | `p207GynecologyKeepsEveryVersion` |
| 18 | `History.screenings` | `p207Screenings` |
| 19 | `Register.replace`, `withdraw`, `inForce`, `all` | `p207*` |
| 20 | `Appointments.schedule`, `Profile.setAppointmentMinutes` | `p203ScheduleRescheduleAndStates`, `profileAndSettings` |
| 21 | `Appointments.onDay`, `inWeek`, `today` | `p203DayWeekAndToday` |
| 22, 23 | `reschedule`, `cancel`, `markMissed`, `markDone` | `p203ScheduleRescheduleAndStates` |
| 24 | `Notes.startFromAppointment` | `p204StartingFromAnAppointmentMarksItDone`, `p204NeitherNoteNorStatusChangeIfTheNoteFails` |
| 25 | `schedule`, `reschedule` | `p203OverlapIsSlotTaken` |
| 43 | `Notes.start`, `saveDraft` | `p204TypeIsAssignedAutomatically`, `p204SubsequentNotesHaveNoFirstNoteSections` |

## Formato exacto del hash `v1`

`hash_contenido` = `"v1:"` + SHA-256 en hexadecimal (minúsculas) de la concatenación de **valores**. Código: `NoteHash`.

Cada valor es: 1 byte de tipo · 4 bytes de longitud (big-endian) · el contenido.

| Tipo | Significado | Contenido |
|---|---|---|
| 0 | nulo | vacío (longitud 0) |
| 1 | entero | 8 bytes, big-endian, con signo |
| 2 | real | 8 bytes big-endian de `Double.doubleToLongBits` |
| 3 | texto | UTF-8, sin normalizar |

El tipo es el del valor guardado en SQLite (`NULL`, `INTEGER`, `REAL`, `TEXT`).

**Nota**, en este orden:

1. Texto `sayab-note-v1`.
2. `id`, `paciente_id`, `cita_id`, `tipo`, `creado_en`.
3. `motivo`, `padecimiento_actual`, `interrogatorio_aparatos`, `evolucion`, `exploracion_fisica`, `resultados_estudios`, `diagnostico`, `tratamiento`, `plan`, `pronostico`.
4. `presion_arterial`, `frecuencia_cardiaca`, `frecuencia_respiratoria`, `temperatura_c`, `saturacion_oxigeno`, `peso_kg`, `talla_cm` (siete nulos si la nota no tiene signos).
5. `cerrada_en`, `firmada_por`, `firmante_nombre`, `firmante_cedula`.
6. Entero con el número de documentos ligados y, por cada uno en orden de `id` ascendente, `id` y `hash_integridad`. Los retirados siguen incluidos (D-026).

**Aclaratoria:**

1. Texto `sayab-addendum-v1`.
2. `id`, `nota_id`, `creado_en`, `contenido`.
3. Firma y documentos, como en los puntos 5 y 6 de la nota.

La anulación es posterior al cierre y queda fuera. Los vectores fijos de `NoteHashTest` se calcularon con un programa aparte (Python) a partir de esta descripción, y coinciden con el código. Cualquier cambio de formato requiere un prefijo nuevo.

## Decisiones técnicas

- `Clinic(Database, Clock)` es la entrada; una conexión con acceso sincronizado.
- Cada operación es una transacción; una llamada anidada se une a la exterior. La fila de bitácora va dentro.
- `ClinicException` y sus subclases llevan mensajes fijos y no encadenan la `SQLException`; al log van solo la clase y el código.
- Búsqueda con las funciones SQL `sayab_fold` y `sayab_digits`, registradas en la conexión y usadas solo en consultas. Sin distinguir acentos (la ñ equivale a n); deben aparecer todas las palabras.
- Duplicado: mismo nombre completo y mismos dígitos de teléfono.
- La fecha de archivado se lee de la última fila `archivar_paciente` (D-028).
- Archivar con cancelación incluye las citas pendientes pasadas.
- IMC con un decimal, redondeado a la mitad hacia arriba. No se guarda.

## Pacientes archivados (D-028, confirmado por el usuario)

- No se les agenda ni **reprograma** una cita, ni se les crea una nota nueva. Sus borradores existentes se guardan y cierran.
- **Sí** se les puede crear, guardar y cerrar una nota aclaratoria: corrige el expediente y no es una atención nueva.
- Sí se pueden editar sus datos y antecedentes, y cancelar o marcar las citas pendientes que se conservaron.

## Límites conocidos

- Sin registro en la bitácora: agendar, «no se presentó», marcar realizada, iniciar nota, antecedentes, perfil y configuración. El esquema no tiene acciones para ello y RQ-34 no las lista. Los antecedentes conservan su historial en sus propias filas (RQ-19).
- `citas_reprogramaciones.creado_en` usa la hora del sistema (la pone un trigger), no el `Clock`.
- El hash solo detecta los cambios hechos **sin recalcularlo**: quien tenga la contraseña de la base puede cambiar el contenido y el hash. Ver «Pendiente».
- El rendimiento de la búsqueda no se midió; recorre todos los pacientes.
- El vínculo de documentos se probó insertando filas: adjuntar es de otro hito.

## Pasos para P2-11 (usuario)

1. Ejecutar `sh .git/p2_commits.sh` (commits firmados).
2. `git push -u origin hito/p2-capa-datos`.
3. En GitHub → Actions, comprobar que «windows-test» termina en verde en esa rama.

## Pendiente para hitos siguientes

- **Bitácora del perfil:** registrar el cambio de nombre o cédula. Requiere agregar una acción a `registro_actividad` en el próximo cambio de esquema.
- **Límite del hash:** solo detecta cambios hechos sin recalcularlo; lo resuelve la firma electrónica (INV-03).
- Interfaz (U-C) · contraseña, acceso y recuperación, con `acceso` y `acceso_fallido` en la bitácora (C4) · documentos en disco · respaldo (C5).
