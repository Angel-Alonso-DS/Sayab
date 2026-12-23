# Hito P0 — Informe (borrador, se completa al cerrar el hito)

## Cifrado de la base

| Parámetro | Valor |
|---|---|
| Biblioteca | `io.github.willena:sqlite-jdbc` 3.53.4.0 (SQLite3 Multiple Ciphers) |
| Cifrado | ChaCha20-Poly1305 (sqleet), etiqueta de 16 bytes por página |
| Derivación de clave | PBKDF2-HMAC-SHA256, 600 000 iteraciones (`setKdfIter`; el valor por defecto es 64 007), sal de 16 bytes en los primeros bytes del archivo |
| Ajustes | `SQLiteMCChacha20Config.getDefault().setKdfIter(600000)`: `legacy=0`, `legacy_page_size=4096`, sin cabecera en claro configurada |
| Por conexión | `PRAGMA foreign_keys=ON` y `PRAGMA recursive_triggers=ON`. La base se crea en modo WAL |

Fuente: [documentación del cifrado](https://utelle.github.io/SQLite3MultipleCiphers/docs/ciphers/cipher_chacha20/) y código fuente del driver.

**Entrega de la clave al driver:** `SQLiteMCChacha20Config.getDefault().setKdfIter(600000).withKey(String).build().createConnection(url)`. El driver ejecuta `PRAGMA key = '…'` y duplica las comillas simples. Con clave vacía no cifra, por eso Sayab la rechaza.

## Cifrado del respaldo (`.sayabbak`, formato 1)

`"SAYABBAK"` (8 bytes) · versión (2) · iteraciones (4) · sal (16) · nonce (12) · texto cifrado y etiqueta.

- AES-256-GCM; clave con PBKDF2-HMAC-SHA256, 600 000 iteraciones; sal y nonce aleatorios en cada respaldo.
- Los 42 bytes de cabecera van como datos autenticados (AAD). Al leer, se rechazan menos de 600 000 o más de 2 000 000 iteraciones.
- Dentro va un ZIP sin compresión con la base (además cifrada), los documentos y `manifest.txt` con los SHA-256. El ZIP en claro no se escribe en disco.
- Copia de la base: `wal_checkpoint(TRUNCATE)`, cierre, comprobación de que no queda `-wal`, copia y apertura de la copia con la contraseña. No hizo falta la API de respaldo de SQLite.
- La contraseña es la misma de la base. **Provisional** (diseño C4 pendiente).

## Manejo de la contraseña

- `char[]` en la API de Sayab y en PBKDF2 (`PBEKeySpec.clearPassword`; los bytes derivados se ponen a cero).
- **No** se puede borrar de memoria: el `String` que exige el driver, las propiedades que conserva la conexión, la sentencia `PRAGMA key`, la memoria nativa de SQLite y las copias internas del JDK (`SecretKeySpec`).

## Tiempo de apertura de la base

NixOS, AMD Ryzen 5 7235HS, datos ficticios, 3 ejecuciones en JVM nueva con 11 aperturas y cierres cada una:

| Medida | Resultado |
|---|---|
| Primera apertura de la JVM (incluye cargar el driver) | 442–464 ms |
| Aperturas siguientes (mediana) | 227–230 ms |
| Respaldo completo con verificación | 1,09–1,10 s |

La interfaz debe abrir la base fuera del hilo de JavaFX. **Pendiente:** medir la apertura en Windows 11 (P0-11).

## Hallazgo corregido: `REPLACE` eludía la inmutabilidad

Con `recursive_triggers=OFF` (valor por defecto), `INSERT OR REPLACE` y `REPLACE INTO` sustituyen una consulta **cerrada**, porque SQLite no dispara los triggers de borrado al reemplazar. Sayab activa `PRAGMA recursive_triggers=ON` en cada conexión (aprobado). Las pruebas P0-03 cubren `INSERT OR REPLACE`, `REPLACE INTO`, `INSERT … ON CONFLICT DO UPDATE` y `UPDATE OR REPLACE`, con una prueba de control sin el ajuste.

## Limitaciones conocidas del esquema v2 (no se corrigen en P0)

- `signos_vitales`, `notas_correccion` y `documentos` ligados a una consulta cerrada **no están protegidos** por triggers: admiten cambios y borrado.
- Los triggers protegen contra errores de la aplicación, **no contra quien tenga la contraseña** y edite la base con otra herramienta: puede dejar `recursive_triggers` desactivado o eliminar los triggers.

## Límites

- Los documentos quedan en claro en la carpeta de documentos (frente a RNF-02).
- Verificar y restaurar cargan el respaldo completo en memoria.
- Los registros de bibliotecas que usan SLF4J se descartan, porque no hay proveedor.
- Probado solo en Linux (NixOS).
