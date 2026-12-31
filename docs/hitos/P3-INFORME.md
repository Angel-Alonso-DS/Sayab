# Informe de cierre — Hito P3, claves y acceso

**Rama:** `hito/p3-claves-acceso` (desde `dev`, `1b0657e`, con P2) · **Fecha:** 30-dic-2026
**Plan aprobado:** D-032. Sin dependencias nuevas.

## Resultado

`nix develop -c ./gradlew clean check`: `BUILD SUCCESSFUL`, **147 pruebas, 0 fallos, 0 omitidas**. Solo en NixOS; Windows está pendiente (P3-13).

## Etapa 0 (P3-01)

NixOS, AMD Ryzen 5 7235HS, Java 25.0.5, sqlite-jdbc 3.53.4.0.

- **Clave en bruto:** sí, con `SQLiteMCChacha20Config.withRawUnsaltedKey(byte[32])`. No pasa por el KDF del driver: abre con cualquier `kdf_iter`, y ni otra clave ni los mismos 64 caracteres hexadecimales como texto abren la base.
- **Apertura** (mediana de 11): clave en bruto **0.9 ms**; texto con 600 000 iteraciones **227 ms**. En Windows no se midió.
- **HKDF:** viene en Java 25 (`javax.crypto.KDF`, `HKDF-SHA256`).

La comprobación de tiempos se hizo con un programa temporal que no está en el repositorio; `DatabaseTest.databaseKeyIsUsedRaw` fija que la clave se usa en bruto.

## Criterios

| ID | Estado | Evidencia |
|---|---|---|
| P3-01 | Cumplido | Sección anterior |
| P3-02 | Cumplido | `AccessTest.p302*` |
| P3-03 | Cumplido | `AccessTest.p303*` (incluye el `acceso` al desbloquear la pantalla, CA-01.4) |
| P3-04 | Cumplido | `AccessTest.p304*` |
| P3-05 | Cumplido (redacción de D-032) | `AccessTest.p305*` |
| P3-06 | Cumplido | `AccessTest.p306RegeneratingTheCode` |
| P3-07 | Cumplido | `KeyFileTest` |
| P3-08 | Cumplido | `AttemptsTest` |
| P3-09 | Cumplido | `AccessTest.p309*` |
| P3-10 | Cumplido | `CryptoTest` (casos 1 a 3 de la RFC 5869), `AccessTest.closedSessionsDoNothingAndKeysDiffer` |
| P3-11 | Cumplido | `MigrationTest`, `PatientsTest.profileAndSettings` |
| P3-12 | Cumplido | `SecretsTest`, `LoggingTest` |
| P3-13 | **Pendiente (usuario)** | Ver «Pasos para P3-13» |
| P3-14 | Cumplido | Este informe |
| P3-15 | Cumplido | `DatesTest` |
| D-032: restaurar y entrar | Cumplido | `RestoreAccessTest` (contraseña y, por separado, código) |

## Trazabilidad

| Requisito | Operación (`app.sayab.security` salvo indicación) | Prueba |
|---|---|---|
| RQ-30 | `Session.changePassword`; `clinic.Profile.updateDoctor` | `p305*`, `profileAndSettings` |
| RQ-32 | `Access.login`, `Session.verifyPassword` | `p303*`, `AttemptsTest` |
| RQ-33 | `Access.recover`, `Session.prepareRecoveryCode` | `p304*`, `p306*` |
| RQ-34 (accesos) | `clinic.Account` | `p308*`, `p305*`, `p306*`, `p304*` |
| RQ-37 (parte de P3) | `backup.BackupService` con `sayab.keys` | `RestoreAccessTest`, `BackupTest` |
| RQ-41 | `Access.prepareFirstStart` y `FirstStart.commit` | `p302*` |
| RNF-02 | Clave de datos, sobres y base cifrada | `p302*`, `DatabaseTest` |
| RNF-03 | Mensajes fijos, sin secretos en logs | `SecretsTest`, `LoggingTest` |

## Formatos exactos

Enteros en big-endian.

### `sayab.keys` (y su copia `sayab.keys.2`)

| Campo | Bytes |
|---|---|
| `SAYABKEY` | 8 |
| versión = 1 | 2 |
| generación | 8 |
| longitud del usuario | 2 |
| usuario, UTF-8, **sin cifrar** | n |
| sobre de contraseña | 81 |
| sobre de recuperación | 81 |
| HMAC-SHA256 de todo lo anterior | 32 |
| SHA-256 de todo lo anterior | 32 |

- **Sobre:** tipo (1 byte: 1 contraseña, 2 código) · iteraciones (4) · sal (16) · nonce (12) · clave de datos cifrada con AES-256-GCM (32 + 16 de etiqueta).
- **AAD de cada sobre:** `SAYABKEY`, versión, tipo, iteraciones, sal y nonce. Así se cambia un sobre sin conocer el secreto del otro.
- **Clave del sobre:** PBKDF2-HMAC-SHA256, 600 000 iteraciones; al leer se admiten de 600 000 a 10 000 000.
- **Claves derivadas:** HKDF-SHA256 sin sal, con `info` = `sayab:v1:database`, `sayab:v1:documents`, `sayab:v1:backups` o `sayab:v1:keys-file` (esta última es la del HMAC).
- Se escribe en `<nombre>.tmp` con `force` y luego se reemplaza de forma atómica; primero `sayab.keys` y después la copia. La generación sube en cada cambio.
- Al abrir se usa la copia íntegra de mayor generación y se repara la otra, solo después de abrirla. Si el secreto no abre la más nueva, no se prueba la anterior: una contraseña ya cambiada no vuelve a valer.

### `sayab.attempts`

`SAYABATT` (8) · versión = 1 (2) · fallos seguidos (4) · último fallo, ms desde 1970 (8) · cantidad (4) · esa cantidad de fechas en ms (8 cada una): fallos aún sin registrar en la bitácora · SHA-256 (32).

Espera desde el 5.º fallo: 30 s, 1, 2, 4, 8 min y tope de **15 min**. Durante la espera no se evalúa ni se cuenta. Cuentan la contraseña, el código y la pantalla de bloqueo.

### Código de recuperación

25 caracteres Crockford Base32 (`0123456789ABCDEFGHJKMNPQRSTVWXYZ`), en 5 grupos de 5 separados por guion. Al leerlo se ignoran guiones y espacios, no distingue mayúsculas, I y L valen 1 y O vale 0. El sobre usa los 25 caracteres sin guiones.

### Respaldo

El mismo contenedor de P0; el ZIP incluye además `sayab.keys`. La contraseña del respaldo es la de la cuenta: cifra el respaldo y abre el archivo de claves.

## Esquema v4 y migración

`db/migracion_v4.sql` añade `usuario.usuario` y reconstruye `registro_actividad` con las 4 acciones nuevas, conservando filas, id, índice y triggers. Una base nueva ejecuta `esquema_v3.sql` y luego la migración. Antes de confirmar se ejecutan `PRAGMA foreign_key_check` e `integrity_check`; si fallan, la base queda en v3. `esquema_v3.sql` ya no se edita.

## Límites conocidos

- **Una copia antigua de `sayab.keys` (o de un respaldo) abre con la contraseña anterior** (o con el código anterior): la clave de datos no cambia. La rotación de la clave de datos queda **después del MVP**.
- **Ventana entre el archivo de claves y la bitácora:** la fila se inserta en una transacción, se escriben las claves y se confirma. Si el equipo se apaga o el `commit` falla entre esos dos pasos, el cambio queda hecho sin registro.
- Si falla solo la escritura de la segunda copia, el cambio vale y la copia se repara al siguiente acceso.
- El driver recibe la clave de la base como `String` (`raw:<hex>`), que Java no permite borrar; por eso su log sigue silenciado. Una contraseña escrita en Unicode descompuesto pasa además por un `String` al normalizarla.
- La espera por intentos es una molestia, no una barrera: borrar o dañar `sayab.attempts` reinicia el contador.
- El usuario está sin cifrar en `sayab.keys`, para mostrarlo en el acceso.
- La lista de contraseñas comunes es corta y propia.
- Los respaldos anteriores a P3 no incluyen `sayab.keys` y ya no se restauran; las bases v3 cifradas con contraseña no se adoptan. No hay datos reales en ninguno.

## Decisiones confirmadas tras la implementación

1. El primer arranque registra un `acceso`.
2. Desbloquear con éxito la pantalla registra un `acceso` (CA-01.4). Comprobar la contraseña para cambiarla o para regenerar el código no lo registra.
3. El usuario no distingue mayúsculas; en la política, la comparación con usuario, nombre y lista tampoco distingue acentos.
4. El código de recuperación sigue válido después de usarlo, hasta que se regenere.

No hay operación para cambiar el nombre de usuario: RQ-30 no la pide.

## Pasos para P3-13 (usuario)

1. Commits firmados.
2. `git push -u origin hito/p3-claves-acceso`.
3. En GitHub → Actions, comprobar que «windows-test» termina en verde en esa rama.

## Pendiente

Interfaz y temporizador de bloqueo; tras usar el código de recuperación, la interfaz sugerirá generar uno nuevo (hito de interfaz) · respaldo v2 con la clave de respaldos (C5), que además resuelve el respaldo automático sin pedir la contraseña · cifrado de documentos (P5) · rotación de la clave de datos (después del MVP).
