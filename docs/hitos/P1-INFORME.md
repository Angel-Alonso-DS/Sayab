# Hito P1 — Informe de cierre

**Rama:** `hito/p1-esquema-v3` (desde `dev`) · **Estado:** implementado y probado en NixOS. Pendiente del usuario: P1-11 (push) y la revisión de la sección 5.

## 1. Criterios

Evidencia: `nix develop -c ./gradlew clean check` → `BUILD SUCCESSFUL`, 65 pruebas, 0 fallos, 0 omitidas (NixOS).

| ID | Estado | Evidencia |
|---|---|---|
| P1-01 | **Cumplido** | `DatabaseTest.p101*`: versión 3, 15 tablas, claves foráneas activas; versiones 0, 2 y 4 rechazadas con un mensaje que solo lleva el número, y la conexión queda cerrada |
| P1-02 | **Cumplido** | `PatientRulesTest` |
| P1-03 | **Cumplido** | `AppointmentRulesTest` |
| P1-04 | **Cumplido** | `NoteRulesTest.p104*`, también con `recursive_triggers=OFF` |
| P1-05 | **Cumplido** | `NoteRulesTest.p105*` (incluye D-026: nota vacía y cita no admitida) |
| P1-06 | **Cumplido** | `NoteRulesTest.p106*` |
| P1-07 | **Cumplido** | `NoteRulesTest.p107*` (incluye D-026: aclaratoria vacía) |
| P1-08 | **Cumplido** | `HistoryRulesTest` |
| P1-09 | **Cumplido** | `AuditLogTest` |
| P1-10 | **Cumplido** | `BackupTest`, `BackupPublishTest`, `DatabaseTest` y `LoggingTest` sobre v3; `p110TriggerMessagesAreFixedTexts` |
| P1-11 | **Pendiente del usuario** | `.github/workflows/windows-test.yml`; `actionlint` sin avisos. Sin ejecutar |
| P1-12 | **Cumplido** | Sección 2 |

**P1-11:** `git push origin dev hito/p1-esquema-v3`; en **Actions** → `windows-test`, confirmar en verde. Si falla, descargar `test-reports`.

## 2. Trazabilidad

| RQ | Esquema (`db/esquema_v3.sql`) | Prueba |
|---|---|---|
| RQ-01 | `pacientes`: CHECK de obligatorios y de valores | `p102ActivationRequiresAllMandatoryData`, `p102InvalidValuesAreRejected` |
| RQ-02 | `pacientes.estado`; `trg_pacientes_estado`; `trg_notas_cierre` | `p102IncompletePatient…`, `p105NoNoteOfAnIncompletePatientIsClosed` |
| RQ-03 | `registro_actividad.campo` (la fila la escribirá la aplicación) | `AuditLogTest` |
| RQ-04 | `idx_pacientes_nombre`; la búsqueda es de la aplicación | — |
| RQ-05 | `estado_previo`; `trg_pacientes_estado`, `trg_pacientes_delete` | `p102ArchivingReturnsToThePreviousState`, `p102NoPatientIsDeletedOrReplaced` |
| RQ-06 | Ninguna restricción: es una advertencia de la aplicación | — |
| RQ-07 | Tablas del expediente; las secciones son de la aplicación | — |
| RQ-08 | `antecedentes`, `alergias`, `gineco_obstetricos`, sin estado de cierre | `HistoryRulesTest` |
| RQ-09 | Apartados de `notas` y `signos_vitales`; ninguno obligatorio en borrador, al menos uno para cerrar (`trg_notas_cierre`) | `p105AnEmptyNoteIsNotClosed`, `p105AnySingleSectionIsEnoughToClose` |
| RQ-10 | `notas.estado` y `hash_contenido`; `trg_notas_insert`, `trg_notas_cerrada`, `trg_notas_delete`, `trg_notas_no_replace*`, `trg_signos_*` | `p104*`, `p105ClosingRequires…`, `p106*` |
| RQ-11 | Consulta sobre `notas.estado = 'borrador'` (aplicación) | — |
| RQ-12 | `creado_en`, `cerrada_en`, `firmada_por`, `firmante_*`; `trg_notas_cierre` | `p105ClosingRequires…` |
| RQ-13 | `notas_aclaratorias` y sus triggers (`trg_aclaratorias_contenido`); anulación en `trg_notas_cerrada` | `p104ClosedNoteAdmitsOnlyItsAnnulment`, `p107*` |
| RQ-14 | `signos_vitales`; el IMC no se guarda | `p106*` |
| RQ-15, 15b, 16 | `antecedentes` (categoría y tipo), `alergias`; grupo sanguíneo solo en `pacientes` | `p108History*`, `p108Allergies` |
| RQ-17 | `gineco_obstetricos`, `trg_gineco_*` | `p108GynaecologicalSnapshotsNeverChange` |
| RQ-18 | `tamizajes` | `p108Screenings` |
| RQ-19 | Retiro único, `reemplaza_id` y vistas `*_vigentes` | `HistoryRulesTest` |
| RQ-20 | `citas.duracion_min`, `configuracion`, `trg_citas_insert` | `p103DurationIsTheConfiguredOne`, `p103StartMustBeAValidLocalTime` |
| RQ-21 | `idx_citas_inicio`; las vistas son de la aplicación | — |
| RQ-22 | `citas_reprogramaciones`, `trg_citas_reprogramacion` | `p103ReschedulingChecksTheIntervalAndKeepsHistory` |
| RQ-23 | `citas.estado`, `trg_citas_update`, `trg_citas_con_nota` | `p103OnlyAPendingAppointmentChanges`, `p103AppointmentWithANote…`, `p103DiscardedAndAnnulledNotes…` |
| RQ-24 | `notas.cita_id`, `trg_notas_cita_*` (mismo paciente; cita pendiente o realizada), `idx_notas_cita`; marcar «Realizada» es de la aplicación | `p105AppointmentOfTheNoteBelongsToThePatient`, `p105NotesAreLinkedOnlyToPendingOrDoneAppointments` |
| RQ-25 | `trg_citas_traslape_*` | `p103WholeIntervalsNeverOverlap`, `p103CancelledAppointmentsDoNotBlock` |
| RQ-28 (Propuesto) | `documentos`: solo retiro con motivo, también si la nota está cerrada (D-026) | `p108DocumentsAre…`, `p108ADocumentOfAClosedNoteCanBeWithdrawnWithAReason` |
| RQ-43 | CHECK de apartados; `idx_notas_primera` | `p105FirstNoteSectionsAndSingleFirstNoteInForce` |

## 3. Decisiones técnicas

- **REPLACE y upsert:** triggers `*_no_replace` rechazan cualquier INSERT o UPDATE que chocaría con una fila existente, así que la inmutabilidad no depende de `PRAGMA recursive_triggers` (que se mantiene). **Consecuencia:** la aplicación no puede usar upsert en esas tablas.
- **Estado inicial:** las notas y aclaratorias nacen en borrador, las citas pendientes y con la duración configurada, los antecedentes sin retirar y los pacientes sin archivar.
- **Firma:** `firmante_nombre` y `firmante_cedula` se copian al cerrar y deben coincidir con `usuario`.
- **Reprogramaciones:** la fila la escribe un trigger; la aplicación no debe insertarla.
- **Signos vitales:** no se borran ni en borrador; un valor se vacía con UPDATE.
- **Una nota vigente por cita** (índice parcial), además de una `primera` vigente por paciente.
- **Contenido para cerrar (D-026):** cuenta cualquier apartado de texto no vacío o al menos un valor en `signos_vitales`, que RQ-09 lista como apartado. «En blanco» incluye espacios, tabuladores, saltos de línea y espacio de no separación. Un documento adjunto no cuenta.
- **Antecedentes:** `categoria` + `tipo`, porque «otro» existe en dos categorías.
- **Fechas:** registros en UTC (`datetime('now')`); citas en hora local `YYYY-MM-DD HH:MM`; `fin` es columna generada. `cerrada_en`, `anulada_en`, `descartada_en` y `retirado_en` exigen `YYYY-MM-DD HH:MM:SS`; `creado_en` no se valida.
- **Vigente:** un antecedente, alergia o tamizaje no retirado y al que ninguna otra fila reemplaza (vistas `*_vigentes`). Retirar el reemplazo no devuelve la vigencia a la fila anterior.
- **Anulación:** columnas en `notas`; las pruebas recorren todas las columnas para que ninguna nueva quede fuera del trigger.

## 4. Riesgos y límites

- **SLF4J y la contraseña.** Sin SLF4J en el classpath, el driver escribe cada sentencia, incluida `pragma key = '<contraseña>'`, en `java.util.logging` (nivel `FINEST`). `Database` apaga el logger `org.sqlite` y lo retiene en un campo `static final`. Si se añade SLF4J **con proveedor**, el driver registrará por esa vía y el apagado no la cubrirá: habrá que desactivar `org.sqlite` en su configuración y repetir P0-05. `LoggingTest` solo vigila `java.util.logging` y la consola. En `poc-javafx` no ocurría porque SLF4J venía sin proveedor con las bibliotecas de interfaz.
- Los triggers protegen contra errores de la aplicación, **no contra quien tenga la contraseña**.
- El contenido del hash no se calcula ni se verifica (P2); hoy basta con que no esté vacío.
- **Sin verificar:** todo en Windows.

## 5. Decisiones y puntos para revisar

**D-026 (aplicada):** no se cierra una nota vacía ni una aclaratoria sin contenido; un documento de una nota cerrada se puede retirar con motivo (el esquema no cambió); una nota solo se liga a una cita pendiente o realizada del mismo paciente; RQ-02 dice «ninguna nota».

**Correcciones de la auditoría:** H1, una cita con una nota vigente (ni descartada ni anulada) no puede pasar a cancelada ni a «no se presentó» (`trg_citas_con_nota`); H2, vistas `*_vigentes`; H3, formato de las fechas de cierre, anulación, descarte y retiro.

**Para revisar:** `parentesco` es obligatorio en los heredofamiliares; la especificación dice «forma por confirmar».

## 6. Para P2

Hash canónico del contenido · registro en la bitácora desde la aplicación · paso de la cita a «Realizada» · preguntar por las citas pendientes al archivar · fecha del acto frente a fecha de captura (RQ-39, propuesto).

### Pendiente para C4/P2 (auditoría, H4)

`registro_actividad.usuario_id` es `NOT NULL DEFAULT 1` y apunta a `usuario`. Antes de crear el perfil de la médica (primer arranque, RQ-41) esa fila no existe, así que registrar un `acceso` o un `acceso_fallido` en ese momento fallaría por la clave foránea. Se resuelve con el diseño de acceso y claves (C4) o en P2. Opciones: crear el perfil antes de cualquier registro, o permitir `usuario_id` nulo solo en los eventos de acceso. El esquema no se cambió.
