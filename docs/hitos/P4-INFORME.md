# Informe de cierre — Hito P4, respaldo v2

**Rama:** `hito/p4-respaldo-v2` (desde `dev`, `2a3db91`, con P3) · **Fecha:** 30-dic-2026
**Plan aprobado:** D-034. Sin dependencias nuevas.

## Resultado

`nix develop -c ./gradlew clean check`: `BUILD SUCCESSFUL`, **166 pruebas, 0 fallos, 0 omitidas** en NixOS.

En Windows, la primera ejecución de `windows-test` pasó 159 pruebas y falló una (`RetentionTest.p407TheLatest…`): construía rutas con `:`. Se corrigió la prueba, sin cambios en el código de producción. Después vinieron las correcciones H1 a H3 de la auditoría, así que falta la ejecución en Windows con ellas (P4-12).

En Windows se omitirán `p407TheChosenFolderIsAppliedWithoutOpeningAnyFile` y `listingOpensNoFile`, que quitan permisos de lectura POSIX; `p407TheChosenFolderIsAppliedByNameAndSize` y `theNewestByTheDateOfItsNameIsProposedFirst` sí corren allí.

## Criterios

| ID | Estado | Evidencia |
|---|---|---|
| P4-01 | Cumplido (redacción de D-034) | `DataFoldersTest` |
| P4-02 | Cumplido | `TamperingTest` |
| P4-03 | Cumplido | `BackupsTest.p403*` |
| P4-04 | Cumplido | `BackupsTest.p404*`, `RetentionTest.p404*` (fallo al verificar lo publicado) |
| P4-05 | Cumplido | `security.RestoreAccessTest.p405*` |
| P4-06 | Cumplido | `RestoreTest.p406*` y las dos pruebas de interrupción |
| P4-07 | Cumplido | `RetentionTest` |
| P4-08 | Cumplido | `BackupsTest.p408*` |
| P4-09 | Cumplido | `MemoryTest`: con `-Xmx48m` crea, verifica y restaura un respaldo con 200 MB de documentos; cargar ese archivo entero en el mismo proceso da `OutOfMemoryError` |
| P4-10 | Cumplido | `MigrationTest` (desde v3 y desde v4) |
| P4-11 | Cumplido | `BackupSecretsTest` |
| P4-12 | **Pendiente (usuario)** | Ver «Pasos para P4-12» |
| P4-13 | Cumplido | Este informe |

## Trazabilidad

| Requisito | Operación (`app.sayab.backup`) | Prueba |
|---|---|---|
| RQ-31 | `Backups.chooseFolder`, `folder` | `theBackupFolderCannotBeInsideTheData` |
| RQ-35 | `Backups.create`, `dueOnClose`, `dueOnLock` | `p404*`, `p408*` |
| RQ-36 | Verificación en `create`; `Result`; `overdue` | `p404*`, `p408Overdue…`, `TamperingTest` |
| RQ-37 (parte sin interfaz) | `Restore.withPassword`, `withRecoveryCode`, `commit`, `recoverInterrupted`, `available` | `p405*`, `p406*`, `RestoreTest` (incluye `listingOpensNoFile`) |
| RNF-03 | Mensajes fijos, sin secretos en logs | `BackupSecretsTest` |

## Formato `.sayabbak` v2

Enteros en big-endian.

| Campo de la cabecera (en claro) | Bytes |
|---|---|
| `SAYABBAK` | 8 |
| versión = 2 | 2 |
| fecha del respaldo, ms desde 1970 (UTC) | 8 |
| versión del esquema | 2 |
| tamaño de bloque = 1 048 576 | 4 |
| sal | 32 |
| longitud de la copia de `sayab.keys` (máx. 65 536) | 4 |
| copia de `sayab.keys` (formato en `P3-INFORME.md`) | n |

Después, los bloques: marca (1 byte; 1 = último) · longitud (4) · texto cifrado y etiqueta de AES-256-GCM.

- **Clave del archivo:** HKDF-SHA256 de la clave de respaldos, con la sal de la cabecera e `info` = `sayab:v2:backup-file`.
- **Nonce (12 bytes):** 3 ceros, índice del bloque (8) y marca (1).
- **AAD:** la cabecera completa, en cada bloque.
- Todos los bloques menos el último llevan exactamente 1 MiB; después del último no puede haber nada.
- **Contenido:** ZIP sin comprimir con `sayab.db`, `sayab.keys` (igual al de la cabecera), `documents/…` y `manifest.txt`, que empieza con `sayab-backup 2` y lleva una línea `file <SHA-256> <tamaño> <nombre>` por archivo.
- **Nombre:** `Sayab-AAAA-MM-DD-HHMM.sayabbak` en hora local, con `-2`, `-3`… si el minuto ya está ocupado.

## Retención (D-034)

- En la carpeta elegida: el más reciente de cada uno de los **últimos 7 días con respaldo**, más el más reciente de cada uno de los **últimos 12 meses naturales**.
- En `respaldos-locales\`: los 2 más recientes.
- Solo se borran archivos **propios**, y se reconocen de forma distinta en cada destino (corrección H1 de la auditoría, que sustituye en la carpeta elegida al choque 1 de D-034):
  - **Carpeta elegida:** nombre con el patrón y coincidencia de **nombre y tamaño** con una fila verificada de la tabla `backups`. No se abre ningún archivo. **Razón:** con «Archivos a petición» de OneDrive, leer un respaldo que solo está en la nube podría descargarlo completo. La fecha para la retención es la de la fila.
  - **`respaldos-locales\`:** nombre con el patrón, cabecera legible y HMAC de su `sayab.keys` válido con la clave de datos actual. No se descifran los bloques.
- Solo se aplica en un destino cuando el respaldo nuevo llegó a él y se verificó allí.
- Cada borrado deja `eliminar_respaldo` en la bitácora; si el archivo no se puede borrar, no queda la fila y se reintenta la siguiente vez.

## F-04, ajuste (D-034)

La regla 1 de F-04 («antes de restaurar se crea automáticamente un respaldo del estado actual», Propuesto) **se sustituye**: la carpeta `datos\` se mueve a `datos-anteriores-AAAA-MM-DD-HHMM\` y no se borra. Funciona también con la base dañada, cuando no se podría respaldar. Las reglas 2 a 4 se mantienen: se verifica antes de tocar nada; la restauración se termina o se deshace; `Restore` entrega la fecha del respaldo y la de los datos para la confirmación.

## Proponer un respaldo al restaurar

`Restore.available` ordena por la **fecha y hora del nombre** (`Sayab-AAAA-MM-DD-HHMM[-n]`, hora local) y **no abre ningún archivo**; solo se lee el que se elija. Consecuencias: un archivo renombrado no aparece en la lista (se puede elegir a mano), y un archivo con el nombre correcto que no sea un respaldo aparece y se rechaza al elegirlo.

## Restaurar en dos pasos

Con datos existentes se escribe `tmp\restauracion.pendiente`, se fuerza su escritura al disco (`force(true)`), se mueve `datos\` y después lo preparado. Si se interrumpe, `recoverInterrupted` termina la restauración si lo preparado sigue ahí, y si no, devuelve los datos anteriores. Después vacía `tmp\`.

## Límites conocidos

1. **En la carpeta elegida, un respaldo que no conste en la base no se borra** nunca: por ejemplo, el que se usó para restaurar (no contiene su propia fila), los posteriores a él y los de otra instalación. El hash registrado no se compara, porque exigiría leer el archivo: otro archivo con el mismo nombre y tamaño se trataría como el respaldo registrado. No se comprobó en Windows que listar, medir y borrar un archivo que está solo en la nube no lo descargue.
2. **Documentos en claro en `tmp\`** desde que se prepara una restauración hasta que se confirma o descarta, o hasta el siguiente arranque. Lo resuelve P5. La verificación no los escribe.
3. Sayab **no sabe si OneDrive subió** el archivo. Tampoco se comprobó cómo sincroniza OneDrive un archivo nombrado con enlace duro.
4. Si se corta la luz mientras se copia, puede quedar un `.sayabbak.part` en el destino. No tiene el nombre final y la retención no lo borra.
5. Restaurar un respaldo antiguo devuelve la contraseña de entonces. Un respaldo no contiene su propia fila en `backups`.
6. Los respaldos de una instalación anterior empezada desde cero no se borran nunca: ocupan espacio hasta que se quiten a mano.
7. `Restore` no comprueba que no haya una sesión o una segunda instancia abierta: debe garantizarlo quien lo llame.
8. No hay aviso por tamaño (no hay umbral definido); `Result.size` lo informa.
9. Los respaldos v1 ya no se leen.

## Para el hito de interfaz

- Llamar `Restore.recoverInterrupted` al arrancar, antes de `Access`.
- Guardar el borrador abierto antes de respaldar.
- Proponer `DataFolders.suggestedBackupFolder` y el respaldo más reciente (`Restore.available`).
- Tras restaurar con el código, pedir una contraseña nueva y sugerir otro código.

## Pasos para P4-12 (usuario)

1. `git push` de la rama `hito/p4-respaldo-v2`.
2. En GitHub → Actions, comprobar que «windows-test» termina en verde en esa rama.

**Verificado por el usuario en Windows:** la variable `%OneDrive%` existe, así que la carpeta propuesta se puede derivar de ella.

## Pendiente

Interfaz y temporizadores · cifrado de documentos (P5) · respaldos incrementales y rotación de la clave de datos (después del MVP).
