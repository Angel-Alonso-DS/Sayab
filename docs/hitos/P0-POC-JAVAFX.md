# Hito P0 — Prueba de concepto JavaFX

**Rama:** `poc-javafx` · **Plazo:** 3 a 5 días de trabajo · **Aprobado por el usuario:** 22-dic-2026
**Propósito:** decidir si JavaFX sirve como stack de Sayab. No es el inicio del producto: el código de esta rama puede descartarse.

## Alcance

1. Proyecto Gradle de **un solo módulo** (`src/main/java`, `src/test/java`, `src/main/resources`), wrapper de Gradle y `flake.nix` con devShell (JDK 25, Gradle y lo que JavaFX necesite en NixOS).
2. Base SQLite **cifrada** con contraseña, creada con `db/esquema_kanara_v2.sql` **sin modificarlo** (solo se añaden `PRAGMA foreign_keys=ON` y `PRAGMA recursive_triggers=ON` por conexión).
3. Datos **ficticios** generados por código: 10 pacientes, 15 citas de la semana actual, 2 consultas (una abierta y una cerrada), 1 PDF de prueba generado por la propia prueba.
4. Pantallas, con el tema de `docs/GUIA_VISUAL.md` sobre AtlantaFX:
   - **Agenda** semanal y diaria con CalendarFX, con las citas ficticias.
   - **Ficha del paciente** (pestaña Resumen del expediente), con sus datos y la lista de sus consultas.
   - **Visor de PDF** dentro de la app (PDFBox renderiza la página a imagen).
5. **Respaldo** cifrado (base de datos, carpeta de documentos y manifiesto con SHA-256) y **restauración** en una carpeta distinta.
6. Workflow `.github/workflows/windows-package.yml`: jpackage en `windows-latest`, con el instalador como artefacto.

## Fuera de alcance

Pantallas o flujos distintos de los anteriores · gestión definitiva de claves y recuperación de contraseña (diseño C4 pendiente: la contraseña solo se pide al abrir y **se documenta como provisional**) · migraciones · cambios al esquema · IA · cualquier dato real.

## Criterios de aceptación

| ID | Criterio | Método |
|---|---|---|
| P0-01 | Con la contraseña correcta la base abre; con una incorrecta, falla. El archivo en disco no contiene en claro una cadena de prueba conocida (por ejemplo, el nombre de un paciente ficticio); tampoco la contienen los archivos `-wal` y `-shm` | T |
| P0-02 | El esquema v2 se aplica sin cambios y las claves foráneas están activas | T |
| P0-03 | Una consulta **cerrada** rechaza UPDATE, DELETE, `INSERT OR REPLACE`, `REPLACE INTO` e `INSERT … ON CONFLICT DO UPDATE` (triggers); una **abierta** admite UPDATE y DELETE | T |
| P0-04 | El respaldo se crea cifrado y se verifica (los hashes coinciden). Si se altera un solo byte, la verificación falla. La restauración en una carpeta vacía reproduce los datos y los documentos | T |
| P0-05 | Tras operar con datos ficticios, ni el log de la app ni las salidas de error contienen textos clínicos de prueba; la contraseña no aparece en logs ni en mensajes de error | T |
| P0-06 | Agenda y ficha del paciente siguen la guía visual. Capturas en `docs/hitos/capturas/` | I + P |
| P0-07 | El PDF de prueba se ve dentro de la app | P |
| P0-08 | **Bitácora de interfaz:** por pantalla, cuántas iteraciones de ajuste hicieron falta y qué problemas dio el CSS de JavaFX o AtlantaFX | I |
| P0-09 | `nix develop -c ./gradlew run` abre la app en NixOS. Si hace falta una solución para GTK u otra dependencia, se documenta | P |
| P0-10 | El workflow de Windows existe y es coherente. Se ejecuta cuando el usuario haga push | I + P |
| P0-11 | En Windows 11 (usuario): RAM total con la agenda abierta (suma de todos los procesos en el Administrador de tareas) y tamaño del instalador; tiempo de apertura de la base cifrada | M |

**Decisión tras el hito (la toma el usuario):** si P0-06 o P0-08 muestran que la interfaz no alcanza el diseño o que la IA pelea con el CSS, se pasa a la alternativa (Tauri + React + sidecar Java). Si falla P0-01 o P0-04, se reevalúa el cifrado antes de cambiar de stack.

## Ajustes aprobados al plan (22-dic-2026)

- **Copia de la base:** vía preferida: cerrar escrituras, `PRAGMA wal_checkpoint(TRUNCATE)`, copiar el archivo ya cifrado y verificar la copia abriéndola con la contraseña. La API de respaldo de SQLite se prueba solo si esto falla.
- **Documentos:** pueden quedar en claro en disco durante P0 (límite frente a RNF-02, a documentar), pero dentro del `.sayabbak` van cifrados.
- **Respaldo:** PBKDF2-HMAC-SHA256 con 600 000 iteraciones o más, sal y nonce aleatorios, y cabecera con versión de formato. El informe documenta los parámetros de cifrado de la base.
- **Workflow de Windows:** instala WiX con `dotnet tool install --global wix` y sube siempre, además del instalador, un app-image comprimido como artefacto separado.
- **CalendarFX:** si no funciona con JavaFX 27, detenerse e informar antes de sustituirlo.
- **Inmutabilidad:** `PRAGMA recursive_triggers=ON` por conexión; sin él, `REPLACE` sustituye una consulta cerrada.
- **Clave de la base:** `setKdfIter(600000)`. El tiempo de apertura se mide en NixOS y, dentro de P0-11, en Windows 11.

## Informe de cierre

`docs/hitos/P0-INFORME.md` con:
1. Versiones exactas usadas y su verificación.
2. Estado de cada criterio (cumplido, no cumplido o pendiente del usuario) con su evidencia.
3. La bitácora de interfaz.
4. Los problemas encontrados en NixOS y en Windows.
5. Los supuestos verificados y los que quedan sin verificar.
6. Los pasos exactos para P0-07, P0-09, P0-10 y P0-11.
