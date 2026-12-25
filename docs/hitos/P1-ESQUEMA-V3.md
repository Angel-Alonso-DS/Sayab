# Hito P1 — Esquema v3 y base de `dev`

**Ramas:** `dev` (desde `main`) y `hito/p1-esquema-v3` (desde `dev`) · **Aprobado por el usuario:** 24-dic-2026 (D-022 a D-025)
**Propósito:** fijar en SQL las reglas clínicas aprobadas (RQ-01 a RQ-25, RQ-15b y RQ-43 de la especificación v0.4), con pruebas, **sin interfaz**. El resultado sirve tanto si el stack final es JavaFX como si es Tauri + React + Java como proceso aparte (la decisión U-C sigue pendiente).

## Etapa 0 — Base de `dev` (un commit en `dev`, antes de crear la rama del hito)

1. `git switch -c dev main`.
2. Traer de `poc-javafx`, con `git checkout poc-javafx -- <rutas>`: `.gitattributes`, `.gitignore`, wrapper de Gradle, `settings.gradle`, `build.gradle`, `flake.nix`, `flake.lock`, `docs/` **sin** `docs/hitos/P0-*` ni `docs/hitos/capturas/`, `db/esquema_kanara_v2.sql`, `AppLog`, los paquetes `db` (solo `Database`) y `backup`, y sus pruebas (`DatabaseTest`, `BackupTest`, `BackupPublishTest`, `LoggingTest`, `TestData`).
3. Reemplazar `CLAUDE.md` y `docs/ESPECIFICACION_FUNCIONAL_MVP.md` por los de este kit, y añadir este archivo.
4. Quitar todo lo de interfaz: dependencias de JavaFX, AtlantaFX, CalendarFX y PDFBox, la tarea `jpackageInput`, `application`/`run` si ya no hay clase principal, y las bibliotecas gráficas del `flake.nix`. Las pruebas que dependan de `SampleData`, `ClinicData` o `Session` se omiten o se adaptan; se documenta cuál.
5. Workflow nuevo `.github/workflows/windows-test.yml`: `./gradlew check` en `windows-latest`, con push a `dev` y a `hito/**`, y `workflow_dispatch`. Mismas prácticas que `windows-package.yml`: acciones fijadas por SHA, `persist-credentials: false`, `permissions: contents: read`, artefacto `test-reports` si falla. `windows-package.yml` no se trae a `dev`.
6. `nix develop -c ./gradlew check` en verde. Un commit. Después: `git switch -c hito/p1-esquema-v3`.

## Alcance del hito

1. `db/esquema_v3.sql`, **nuevo**, a partir de Kanara v2 y de `docs/COTEJO_ESQUEMA_KANARA_V2.md`. `esquema_kanara_v2.sql` se conserva sin cambios como referencia. Cada tabla, CHECK y trigger lleva un comentario con el RQ que implementa.
2. `PRAGMA user_version = 3`. `Database` crea las bases nuevas con v3 y **rechaza abrir** una base con otra versión, con un mensaje sin datos clínicos. No hay migración desde v2: no existen datos reales.
3. Pruebas JUnit **a nivel SQL** (JDBC sobre la base cifrada) para cada criterio.
4. `docs/hitos/P1-INFORME.md`.

## Fuera de alcance

Interfaz · servicios o repositorios Java más allá de lo que necesiten las pruebas · cálculo y formato canónico del hash de cierre (P2; aquí solo la columna y su obligatoriedad) · autenticación, claves y recuperación (C4) · cambios al respaldo (C5: OneDrive, `%LOCALAPPDATA%`, temporales) · gestión de archivos de documentos en disco · validación de CURP · IA.

## Modelo (orientativo; las decisiones técnicas son de Claude Code y se documentan)

| Tabla | Contenido y reglas | RQ |
|---|---|---|
| `usuario` | Una sola fila (`CHECK (id = 1)`): nombre y cédula profesional. **Sin** contraseña ni roles (C4; D-023). Sin tabla `sesiones` | RQ-12; D-023 |
| `pacientes` | Nombre(s), apellido paterno y materno (al menos uno), sexo, fecha de nacimiento, **grupo sanguíneo** (8 grupos o `desconocido`), teléfono, CURP (UNIQUE), correo, dirección; `estado` `incompleto` / `activo` / `archivado`. `incompleto` exige solo nombre y teléfono; `activo` exige todos los obligatorios (CHECK). Un incompleto se puede archivar; al desarchivarlo vuelve a su estado anterior | RQ-01, RQ-02, RQ-05 |
| `antecedentes` | Tipo: `heredofamiliar`, patológico (`cronica`, `quirurgico`, `hospitalizacion`, `traumatismo`, `transfusion`, `otro`), no patológico (`tabaco`, `alcohol`, `otras_sustancias`, `alimentacion`, `religion`, `inmunizaciones`, `otro`); descripción; parentesco para heredofamiliares. **Solo se agrega**: un cambio es una fila nueva con `reemplaza_id`; retirar fija `retirado_en` y `motivo_retiro` una sola vez | RQ-15, RQ-15b, RQ-16, RQ-19 |
| `alergias` | Como en v2, con las mismas reglas de retiro que `antecedentes` | RQ-16, RQ-19 |
| `gineco_obstetricos` | Fotografías: cada guardado es una fila nueva; la vigente es la más reciente. Menarca, ciclos, FUR, IVSA, gestas, partos, cesáreas, abortos, método de planificación familiar, parejas sexuales, ITS. Sin UPDATE, DELETE ni retiro: se corrige con una fila nueva | RQ-17, RQ-19 |
| `tamizajes` | `pap` o `mastografia`, fecha y resultado. Solo se agrega; retiro como en `antecedentes` | RQ-18 |
| `citas` | `inicio` en hora local (`YYYY-MM-DD HH:MM`), `duracion_min` copiada de la configuración al agendar, `fin` calculado (por ejemplo, columna generada). Estados `pendiente` / `realizada` / `no_se_presento` / `cancelada`; solo se sale de `pendiente`; solo una cita pendiente se reprograma. **Sin traslape por intervalo** entre citas no canceladas, al insertar y al reprogramar; dos citas que solo se tocan (fin = inicio) sí se admiten. Sin `motivo` ni `notas` | RQ-20, RQ-22, RQ-23, RQ-25 |
| `citas_reprogramaciones` | Fecha y hora anterior y nueva de cada reprogramación. Solo se agregan filas | RQ-22 |
| `notas` | `tipo` `primera` / `subsecuente`, fijo al crearse. Apartados: motivo, evolución, exploración física, resultados de estudios, diagnóstico, tratamiento e indicaciones, plan y pronóstico; `padecimiento_actual` e `interrogatorio_aparatos` **solo** si `tipo = 'primera'` (CHECK). Una sola `primera` vigente (ni anulada ni descartada) por paciente. `estado` `borrador` / `cerrada` / `descartada`; sin DELETE. Al cerrar son obligatorios `cerrada_en`, `firmada_por` y `hash_contenido`. Ninguna nota se cierra si el paciente está incompleto. Enlace opcional a la cita | RQ-08 a RQ-10, RQ-12, RQ-24, RQ-43 |
| `signos_vitales` | 1:1 con la nota: PA, FC, FR, temperatura, SpO₂, peso y talla. El IMC **no** se guarda | RQ-14 |
| `notas_aclaratorias` | Solo sobre una nota **cerrada** y no anulada. `borrador` → `cerrada` / `descartada`, sin DELETE; al cerrar, `cerrada_en`, `firmada_por` y `hash_contenido`. Una cerrada se corrige con otra | RQ-13 |
| `documentos` | Como en v2, más `nota_id` o `aclaratoria_id` opcionales y retiro con motivo. Solo se puede ligar a una nota o aclaratoria en **borrador**, y el enlace no cambia después (Propuesto (Claude), revisable) | RQ-26, RQ-28 |
| `registro_actividad` | `accion` de una lista cerrada (CHECK), `entidad`, `entidad_id`, `campo` (para RQ-03: solo nombres de columna de `pacientes`), fecha. **Sin columna de texto libre** | RQ-03, RQ-34; RNF-03 |
| `configuracion` | `duracion_cita_min` (por omisión 50) y la carpeta de respaldo | RQ-20, RQ-31 |
| `backups` | v2 más `cifrado` (siempre 1), destino y resultado de la verificación | RQ-35, RQ-36 |

Marcas de tiempo de registro en UTC (`datetime('now')`); citas en hora local. Se documenta la elección.

## Criterios de aceptación

| ID | Criterio | Método |
|---|---|---|
| P1-01 | La base nueva queda en `user_version = 3`, con claves foráneas activas; una base con otra versión se rechaza sin exponer datos | T |
| P1-02 | Un paciente `incompleto` se crea con nombre y teléfono; no pasa a `activo` sin los datos obligatorios; `desconocido` cuenta como grupo sanguíneo capturado; ningún paciente se borra | T |
| P1-03 | Las citas no se enciman (inserción y reprogramación, incluidas las que empiezan a mitad de otra); una cancelada no bloquea; las transiciones de estado siguen §5.2; ninguna cita se borra | T |
| P1-04 | Una nota cerrada rechaza UPDATE, DELETE, `INSERT OR REPLACE`, `REPLACE INTO` e `INSERT … ON CONFLICT DO UPDATE`; la única modificación admitida es la anulación (motivo obligatorio, una sola vez, sin tocar el contenido). Un borrador admite UPDATE y pasa a descartada; no se borra. Una descartada no admite cambios | T |
| P1-05 | No se cierra una nota sin `cerrada_en`, `firmada_por` y `hash_contenido`; ninguna nota se cierra con el paciente incompleto; `padecimiento_actual` e `interrogatorio_aparatos` se rechazan en una `subsecuente`; no hay dos `primera` vigentes por paciente | T |
| P1-06 | Los signos vitales de una nota cerrada no se insertan, modifican ni borran | T |
| P1-07 | La aclaratoria solo se crea sobre una nota cerrada y no anulada; una vez cerrada o descartada es inmutable (mismas variantes que P1-04) | T |
| P1-08 | Antecedentes, alergias, gineco-obstétricos, tamizajes y documentos: sin DELETE. La única modificación es el retiro, una vez y con motivo, salvo gineco-obstétricos, que no admite ninguna. Un reemplazo conserva la fila anterior | T |
| P1-09 | La bitácora solo admite acciones de la lista, no tiene texto libre y no admite UPDATE ni DELETE | T |
| P1-10 | Las pruebas de P0 que se conservan (cifrado, respaldo, logs) pasan con el esquema v3; ningún texto clínico de prueba aparece en logs ni en mensajes de error, incluidos los de los triggers | T |
| P1-11 | `windows-test.yml` pasa en `windows-latest` cuando el usuario hace push | P |
| P1-12 | El informe tiene una tabla de trazabilidad RQ → tabla/CHECK/trigger → prueba | I |

## Reglas para Claude Code

- Si algo del modelo choca con la especificación o deja una regla clínica sin poder garantizarse en SQL, **parar y preguntar**; no resolverlo en silencio.
- Las decisiones técnicas (nombres, tipos, índices, forma exacta de los triggers) son libres y se documentan en el informe.
- Commits pequeños. Sin push. Sin tocar `poc-javafx`.

## Informe de cierre

`docs/hitos/P1-INFORME.md`: estado de cada criterio con su evidencia; trazabilidad (P1-12); decisiones técnicas tomadas; supuestos verificados y sin verificar; qué quedó para P2.
