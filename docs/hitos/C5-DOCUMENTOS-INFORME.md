# C5 — Respaldo v3 con los documentos aparte (D-053, D-054)

Rama `hito/c5-documentos`. Diseño: `docs/DISENO_C5_RESPALDO.md` v0.3. Sin dependencias nuevas y sin migración de la base (sigue en v6). Todos los datos de prueba fueron ficticios, en carpetas temporales propias, y se borraron.

**Base de la rama:** el encargo pedía salir de `dev` con P7 ya fusionado, pero `origin/dev` (`ec372fc`) no lo tenía. Como es ancestro de `hito/p7-pruebas-tecnicas`, la rama sale de la punta de P7 (`6e26565`): el mismo árbol que tendría `dev` tras fusionarlo.

## 1. Qué cambió

| Tema | Comportamiento |
|---|---|
| Formato v3 | El `.sayabbak` lleva la base, `sayab.keys`, `documentos.txt` (id, tamaño cifrado esperado y nombre) y el manifiesto. Se escribe v3; se leen v2 y v3. |
| Copia única | `documentos\<id>.sayabdoc` en la carpeta elegida, byte por byte. Se listan nombres y tamaños; solo se copia lo que falta. Cada copia va a `.part`, se verifica con el hash de la base y solo entonces recibe su nombre. |
| Orden | Documentos antes que el `.sayabbak`. Si la copia falla, no se publica respaldo en la carpeta; la copia local se intenta igual. |
| Conflicto | Otro tamaño: no se toca, respaldo `incompleta`, aviso y registro solo del id. |
| Sin espacio | «La carpeta de respaldo no tiene espacio.», sin archivos a medias. Se decide por los bytes libres del disco, no por el texto del error (depende del idioma). |
| Revisión local | Existencia y tamaño en cada respaldo y en el Inicio, sin abrir archivos. |
| Revisión semanal | Hilo propio de prioridad mínima; solo lee archivos, no usa la conexión a la base. Arranca al entrar o al bloquear si pasaron 7 días; se detiene al cerrar la sesión. Lo dañado se marca en el siguiente respaldo y se vuelve a comprobar en cada uno, por si se reparó. |
| Retención | Los v3 se depuran siempre. Los v2 no se borran mientras falte un documento o haya un conflicto. Se distinguen por la columna `backups.alcance` (`solo_bd` en v3), sin abrir archivos. |
| Restauración | Toma cada documento de `datos\` (misma computadora) o de `documentos\` junto al respaldo y lo verifica, con «Copiando documentos: N de M». Si faltan, se listan (nombre y paciente) **antes** de reemplazar nada, con «Continuar» o «Volver». Mientras copia, «Atrás» no hace nada. |
| Inicio | Documentos faltantes o dañados, o si no, «El último respaldo en la carpeta elegida quedó incompleto.». Ya no descifra nada. |

## 2. Pruebas

`nix develop -c ./gradlew --offline check --rerun-tasks`: BUILD SUCCESSFUL, **355 pruebas, 0 fallas, 0 omitidas** (334 anteriores y 21 nuevas), en Linux.

| Criterio pedido (T) | Prueba (`DocumentCopiesTest`) |
|---|---|
| Un segundo respaldo no vuelve a copiar documentos | `aSecondBackupCopiesNoDocumentAgain` |
| Un documento nuevo se copia antes de publicar | `aNewDocumentIsCopiedBeforeTheBackupIsPublished` |
| Otro tamaño: no se toca, queda incompleta | `aCopyOfAnotherSizeIsLeftAloneAndTheBackupIsIncomplete` |
| Sin espacio: mensaje y nada a medias | `withoutRoomForADocument…`, `withoutRoomForTheBackup…` |
| Copia alterada detectada al restaurar | `anAlteredCopyIsDetectedWhenRestoring` |
| Restaurar con faltantes termina y los lista | `restoringWithMissingDocumentsFinishesAndListsThem` y `DocumentRestoreTest` |
| Un v2 sigue restaurándose | `aVersion2BackupIsStillRestored` |
| El Inicio no descifra documentos | `checkingWithoutTheWeeklyCheckDecryptsNothing` |
| Listar la carpeta no abre archivos (H1) | `listingTheFolderOpensNoFile` |
| Retención: v3 con faltantes; v2 con faltantes | `backupsWithoutDocumentsArePruned…`, `noBackupWithDocumentsIsRemoved…` |

Además, una comprobación manual (no automatizada): un respaldo v2 **creado con el código de P7** (`6e26565`), restaurado con el nuevo, dio 20 de 20 documentos idénticos byte a byte. En las pruebas, el v2 lo escribe `LegacyBackups`.

**Pruebas anteriores que cambiaron porque cambió el comportamiento:**

- `DocumentsBackupTest`: con faltantes, los v3 ahora sí se depuran; un archivo alterado del mismo tamaño se detecta tras la revisión semanal, no al instante.
- `BackupsTest`: un archivo sin fila en `documents\` ya no viaja en el respaldo.
- `MemoryTest`: ahora usa una base de 100 MB y 4 documentos de 50 MB, con 48 MB de montón.
- `TamperingTest`: rellena la base para tener varios bloques.

## 3. Mediciones

Mismo equipo y método que P7 (`P7-PRUEBAS-INFORME.md` §2): NVMe, caché caliente, sin antivirus y **nada en Windows**. La «carpeta de OneDrive» es una carpeta local: no incluye la subida.

Datos: base de 5 años (98.7 MB) con 2 400 documentos reales (10 por semana, 3.74 GB). Para 30 por semana se midieron 1 440 documentos sobre la misma base (2.29 GB) y se **extrapoló** a 7 200 (≈11 GB).

| 5 años, carpeta + local | P7 (v2), 10 / 30 | C5, 10 (medido) | C5, 1 440 docs (medido) | C5, 30 (extrapolado) |
|---|---|---|---|---|
| Primer respaldo | ≈50 s / ≈2 min | **20.7 s** | 16.4 s | ≈40–65 s |
| Respaldo posterior | igual que el primero | **4.4 s** | 4.4 s | ≈5 s |
| Restaurar (verificar y traer documentos) | ≈20 / ≈55 s | **12.1 s** | 7.0 s | ≈40 s |
| Inicio completo, mediana | ≈4 / ≈12 s | **0.29 s** | 0.28 s | ≈0.31 s |
| — de ello, documentos | ≈4 / ≈12 s | **13 ms** | 9 ms | ≈40 ms |
| Revisión semanal (en segundo plano) | — | 6.2 s | 2.7 s | ≈27 s |
| Cada respaldo nuevo (lo que sube) | 3.8 / 11 GB | 99 MB + lo nuevo | 99 MB + lo nuevo | 99 MB + lo nuevo |
| Carpeta con la retención completa | 64 / 187 GB | ≈5.4 GB | — | ≈12.6 GB |

- La primera carga del Inicio en el proceso fue de 0.33 s (P7, con 1 año de documentos: 6.7 / 8.6 s).
- Medido en la carpeta tras dos respaldos: 3.84 GB (documentos una vez y dos `.sayabbak`). Las cifras con retención completa son cálculo: documentos + ≈1.7 GB de `.sayabbak` (P7 §4.5). La primera subida son todos los documentos.
- Las cifras de P7 a 5 años también eran extrapoladas.

## 4. Decisiones mías, para revisar

1. **Archivo nuevo `datos\revision-documentos.txt`:** fecha de la última revisión semanal y nombres (identificadores al azar) de los archivos dañados. No está en el diseño; sin él habría que migrar la base. No entra en los respaldos.
2. **Los v2 también se protegen con un conflicto**, no solo con un faltante: pueden tener la única copia buena de ese documento.
3. **Textos nuevos:** «Copiando documentos: N de M», la pantalla «Faltan documentos», «El último respaldo en la carpeta elegida quedó incompleto.», «Quedó una copia en esta computadora.» tras el aviso de espacio y «No hay espacio en esta computadora para restaurar.».

## 5. Pendiente y limitaciones

- **Tandas en segundo plano para una carpeta nueva** (§4.1): aplazadas a P8 (aprobado). Hoy el respaldo copia todo de una vez, con avance, y mientras tanto el hilo de trabajo está ocupado.
- **Un conflicto no se puede resolver desde la app:** hay que apartar a mano el archivo de `documentos\`.
- Una copia alterada **sin cambiar de tamaño** en la carpeta solo se detecta al restaurar.
- Los v2 que ya estén en la carpeta siguen ocupando espacio hasta que la retención los retire (hasta 12 meses).
- Restaurar en la misma computadora sigue sin pantalla (P8); la clase ya reutiliza los documentos de `datos\`.
- **No ejecutado en Windows.** Las dos pruebas que quitan permisos de lectura se omiten allí.

## 6. Pruebas manuales en Windows 11 (P)

Con la versión instalable de esta rama y datos ficticios:

1. **Copia única:** adjuntar dos PDF de prueba, cerrar. En la carpeta de respaldo debe haber `documentos\` con dos `.sayabdoc`. Anotar su fecha, cerrar otra vez: la fecha no cambia y hay otro `.sayabbak`.
2. **H1 con OneDrive:** usar «Liberar espacio» sobre `documentos\`, adjuntar otro documento y cerrar. Los dos anteriores deben seguir solo en la nube (icono de nube).
3. **Conflicto:** abrir un `.sayabdoc` de la carpeta con el Bloc de notas, agregar una letra y guardar; cerrar Sayab. Debe avisar de 1 documento que no coincide.
4. **Restaurar:** en otra computadora o con datos vacíos, borrar antes un `.sayabdoc` de la carpeta. Debe listarlo; «Continuar» entra y el Inicio avisa de 1 documento.
5. **Restaurar un v2** hecho con la versión anterior.
