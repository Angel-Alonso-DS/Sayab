# Informe de cierre — Hito P5, documentos cifrados en disco

**Rama:** `hito/p5-documentos` (desde `dev`, `84a6e89`, con P4) · **Fecha:** 30-dic-2026
**Plan aprobado:** D-035. Sin dependencias nuevas ni migración.

## Resultado

`nix develop -c ./gradlew clean check`: `BUILD SUCCESSFUL`, **182 pruebas, 0 fallos, 0 omitidas** en NixOS. Windows, pendiente (P5-10).

## Criterios

| ID | Estado | Evidencia |
|---|---|---|
| P5-01 | Cumplido | `DocumentsTest.p501*` |
| P5-02 | Cumplido | `DocumentsTest.p502*` |
| P5-03 | Cumplido | `DocumentsTest.p503*` |
| P5-04 | Cumplido | `DocumentsTest.p504*` |
| P5-05 | Cumplido | `DocumentsTest.p505*` |
| P5-06 | Cumplido | `DocumentsTest.p506*` |
| P5-07 | Cumplido, ver límite 6 | `DocumentsTest.p507*`, `DocumentsBackupTest.p508*` (respaldos locales) |
| P5-08 | Cumplido | `DocumentsBackupTest.p508*` |
| P5-09 | Cumplido | `DocumentsSecretsTest` |
| P5-10 | **Pendiente (usuario)** | `git push` de la rama y «windows-test» en verde |
| P5-11 | Cumplido | Este informe |

Añadido por D-035: la verificación de un respaldo exige el archivo de cada fila de `documentos` (`DocumentsBackupTest.aBackupThatLacksTheFileOfADocumentIsNotMade`).

`.gitignore` ignoraba cualquier carpeta `documents/`; se añadió una excepción solo para el paquete Java `app.sayab.documents`.

## Trazabilidad

| Requisito o decisión | Operación | Prueba |
|---|---|---|
| RQ-26 | `Documents.attach`, `attachToNote`, `attachToAddendum` | `p501*`, `p505*` |
| RQ-27 (sin interfaz) | `Documents.read`, `list` | `p503*` |
| RQ-28 | `Documents.withdraw` | `p505Withdrawn…` |
| RNF-02, D-029 | Formato `.sayabdoc` | `p502*`, `p507*` |
| RNF-03 | Mensajes fijos; el log solo anota cuántos archivos se apartan | `DocumentsSecretsTest` |
| RNF-08 | Archivo fuera de la base, con su hash | `p504*` |
| D-025, D-026 | Enlace solo a borradores; retiro tras el cierre | `p505*` |

## Formato `.sayabdoc` v1

Nombre: `<identificador en 32 hex>.sayabdoc`. Enteros en big-endian.

| Cabecera | Bytes |
|---|---|
| `SAYABDOC` | 8 |
| versión = 1 | 2 |
| tamaño de bloque = 1 048 576 | 4 |
| sal | 32 |
| identificador aleatorio | 16 |

- **Bloques** (`security.BlockStreams`, los mismos del respaldo v2): marca (1; 1 = último) · longitud (4) · AES-256-GCM. Nonce: 3 ceros, índice (8) y marca. Todos menos el último llevan 1 MiB.
- **Clave por archivo:** HKDF-SHA256 de la clave de documentos, con la sal e `info` = `sayab:v1:document-file`.
- **AAD:** la cabecera completa. El identificador debe coincidir con el nombre del archivo, y este con `ruta_archivo`: así se detecta un intercambio.
- **En la base:** `hash_integridad` = SHA-256 del original, 64 hex en minúsculas; `ruta_archivo` = nombre del archivo, relativo a `documents\`; `nombre_archivo` = nombre original; `mime_type` = `application/pdf`, `image/jpeg` o `image/png`; `tipo` queda vacío (nada define sus valores).

`BlockStreams` se extrajo de `BackupFormat`; el formato del respaldo no cambia.

## Reglas

- **Tamaño máximo:** 50 MiB (52 428 800 bytes), Propuesto, revisable con V3-5.
- **Tipo:** por la firma al inicio del contenido; la extensión no cuenta.
- **Adjuntar:** se cifra a `.part`, se fuerza al disco, se renombra y después se inserta la fila con `adjuntar_documento`. Si la fila falla, se borra el archivo recién escrito.
- **Cuarentena:** `Documents.open` mueve a `cuarentena\` todo archivo de `documents\` sin fila, también los `.part`. No borra ni sobrescribe (añade un prefijo `2-`, `3-`…). El log solo anota cuántos.
- **Paciente archivado (D-035):** admite adjuntos al expediente y a sus borradores existentes.
- **Respaldo:** los documentos entran tal cual; los `.part` quedan fuera.

## Límites conocidos

1. **El archivo original que ella elige sigue en claro fuera de Sayab** (por ejemplo, en Descargas). Sayab no lo borra. **La interfaz sugerirá borrarlo.**
2. **Si falta el archivo de un documento, ningún respaldo nuevo se publica**, tampoco de las notas y demás datos, hasta que el archivo vuelva a estar. La aplicación no ofrece cómo repararlo: retirar el documento no basta. La única vía desde Sayab es restaurar un respaldo anterior, perdiendo lo posterior.
3. La firma identifica el tipo, pero no comprueba que el PDF o la imagen estén íntegros.
4. Un documento retirado de un borrador sigue ligado y entra en el hash de cierre de la nota (D-026).
5. `cuarentena\` no entra en los respaldos y nadie la vacía.
6. En memoria pueden quedar copias del contenido que Java no permite borrar, y Windows puede paginarlas a disco. La búsqueda del marcador no cubre eso, ni el índice `-shm` de la base, que no guarda contenido.
7. El cifrado protege los archivos en disco, no un equipo con la sesión abierta.

## Para el hito de interfaz

- Llamar `Documents.open` justo después de iniciar sesión, antes de cualquier otra operación.
- Sugerir borrar el archivo original tras adjuntarlo.
- Mostrar de forma visible un respaldo fallido y su mensaje.
- Ver los documentos desde memoria, sin archivos temporales ni programas externos (RQ-27).

## Pendiente

Visor y selección de archivo (interfaz) · exportar e imprimir (U-E) · otros formatos.
