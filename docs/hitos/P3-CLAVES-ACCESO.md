# Hito P3 — Claves y acceso

**Rama:** `hito/p3-claves-acceso` (desde `dev`, **con P2 ya fusionado**) · **Aprobado por el usuario:** 25-dic-2026 (D-029; añadidos D-030 y D-031)
**Diseño:** `docs/DISENO_C4_ACCESO_CLAVES.md` (v0.2), que se copia al repositorio en este hito.
**Propósito:** implementar §3 a §5 del diseño **sin interfaz**: la clave de datos y sus dos sobres, el archivo de claves, el acceso, la recuperación, los intentos fallidos y el esquema v4 con su migración.

## Etapa 0 — Comprobación técnica (antes del plan)

1. Comprobar si `io.github.willena:sqlite-jdbc` (SQLite3MC, ChaCha20) acepta una **clave en bruto** de 32 bytes sin pasar por su KDF, y con qué API.
2. Medir en NixOS el tiempo de abrir la base: (a) con la clave en bruto, si existe; (b) con la clave derivada pasada como texto, con el KDF actual (600 000 iteraciones).
3. Comprobar si Java 25 trae HKDF en `javax.crypto.KDF`. Si no, implementarlo con HMAC-SHA256 según la RFC 5869.

Reportar los resultados junto con el plan.

## Antes de escribir código

Presentar un **plan breve** y **esperar la aprobación del usuario**. El plan debe incluir:
- los paquetes y las clases públicas;
- el formato exacto del archivo de claves y del archivo de intentos;
- cómo se hace la migración v3 → v4;
- cualquier choque con el diseño o con la especificación.

## Alcance

1. **Clave de datos (CD):**
   - 32 bytes de `SecureRandom`, creados en el primer arranque.
   - Con HKDF-SHA256 y etiquetas distintas se derivan la clave de la base, la de documentos y la de respaldos. Las dos últimas solo se exponen; su uso queda para C5 y P5.
2. **Sobres:**
   - La CD se envuelve con AES-256-GCM. La clave de cada sobre se deriva con PBKDF2-HMAC-SHA256 (600 000 iteraciones, sal de 16 bytes, nonce de 12 bytes).
   - Hay un sobre para la contraseña y otro para el código de recuperación.
3. **Archivo de claves `sayab.keys`:**
   - Formato versionado: magic, versión, parámetros y sobres, con la cabecera autenticada como AAD.
   - Escritura atómica: temporal en la misma carpeta y luego reemplazo.
   - **Dos copias.** Al abrir se verifican ambas. Si una está dañada, se usa la otra y se repara; si están dañadas las dos, aparece un error claro.
4. **Base de datos:** `Database` recibe la clave derivada, ya no la contraseña. Usa la clave en bruto si la Etapa 0 lo confirma; si no, la pasa como texto de alta entropía.
5. **Código de recuperación:**
   - 25 caracteres Crockford Base32 en 5 grupos de 5.
   - Al introducirlo se normaliza: no distingue mayúsculas, ignora guiones y espacios, e I/L → 1 y O → 0.
6. **Servicio de acceso** (con `Clock` inyectable):
   - **Primer arranque:** perfil (nombre, cédula), usuario y contraseña → devuelve el código **una sola vez**.
   - **Entrar** con usuario y contraseña.
   - **Recuperar** con el código y una contraseña nueva.
   - **Cambiar la contraseña** con la actual.
   - **Regenerar el código** con la contraseña.
   - **Verificar la contraseña** en la pantalla de bloqueo, con la base abierta.
7. **Intentos fallidos:**
   - Se guardan en `sayab.attempts`, sin secretos, aparte del archivo de claves.
   - Tras 5 fallos seguidos, una espera creciente (30 s, 1 min, 2 min…, con un tope que se documenta).
   - En el siguiente acceso correcto se escribe un `acceso_fallido` por cada fallo pendiente, con su fecha, y un `acceso`.
   - Los fallos en la pantalla de bloqueo se registran al momento.
8. **Política de contraseña:**
   - Mínimo 10 caracteres, sin reglas de combinación.
   - Se rechaza si es igual al usuario o al nombre, o si está en una lista corta de contraseñas comunes, guardada como recurso.
9. **Secretos en memoria:**
   - Contraseña, código y claves en `char[]` o `byte[]`, limpiados después de usarlos.
   - Se documenta el límite del `String` que recibe el driver.
10. **Esquema v4 y migración:**
    - Columna `usuario` en `usuario`.
    - Acciones nuevas en `registro_actividad`: `cambiar_contrasena`, `recuperar_acceso`, `regenerar_codigo` y `editar_perfil`.
    - Un mecanismo de migración por `user_version`, en una transacción, que lleve una base v3 a v4 **conservando todas las filas, sus id, los índices y los triggers**.
    - `Profile.updateDoctor` registra `editar_perfil` (pendiente de D-028).
11. **Mensajes:** fijos y genéricos. «Usuario o contraseña incorrectos» no dice cuál de los dos falló.
12. **Fechas de registro (hallazgo de D-030):** toda fecha de registro que sale de `app.sayab.clinic` (creación, cierre, anulación, descarte, retiro, bitácora) se entrega como `Instant`, nunca como `LocalDateTime` en UTC. Las citas siguen en hora local.
13. **`CLAUDE.md`:** actualizar la sección «Stack» según D-031 (JavaFX definitivo, con agenda propia; la interfaz llega en un hito propio y `dev` sigue sin dependencias de interfaz).

## Fuera de alcance

Interfaz y temporizador de bloqueo (solo la operación de verificar) · respaldo v2 (C5; el `BackupService` actual sigue funcionando y sus pruebas pasan) · cifrado de documentos (P5) · DPAPI y Windows Hello · Argon2 · dependencias nuevas.

## Criterios de aceptación

| ID | Criterio | Método |
|---|---|---|
| P3-01 | Resultados de la Etapa 0 en el informe: clave en bruto (sí/no y API), tiempos de apertura, HKDF disponible o implementado | I |
| P3-02 | El primer arranque crea el perfil, el usuario, dos copias del archivo de claves y la base. La base **no** se abre usando la contraseña como clave | T |
| P3-03 | Entrar con la contraseña correcta funciona; con una incorrecta o un usuario incorrecto aparece el mismo mensaje genérico | T |
| P3-04 | Recuperación: el código, también escrito en minúsculas, con espacios o con I/L/O, abre y fija una contraseña nueva; la anterior deja de funcionar; un código incorrecto se rechaza; queda `recuperar_acceso` | T |
| P3-05 | Cambiar la contraseña no vuelve a cifrar la base: después del cambio abre con la misma clave en bruto, y la generación del archivo de claves aumentó; la contraseña anterior deja de funcionar; queda `cambiar_contrasena` | T |
| P3-06 | Regenerar el código: el anterior ya no abre, el nuevo sí; queda `regenerar_codigo` | T |
| P3-07 | Archivo de claves: alterar la cabecera o un sobre se detecta. Con una copia dañada se abre con la otra y se repara; con las dos dañadas, error claro. Si la escritura se interrumpe, el archivo anterior queda intacto | T |
| P3-08 | Intentos: la espera empieza tras 5 fallos y crece, con el `Clock` de la prueba; el contador sobrevive a un reinicio; el siguiente acceso correcto escribe un `acceso_fallido` por cada fallo y un `acceso` | T |
| P3-09 | Política de contraseña: largo mínimo, igual al usuario o al nombre, y lista común | T |
| P3-10 | HKDF pasa los vectores de prueba de la RFC 5869, y las claves de base, documentos y respaldos son distintas | T |
| P3-11 | Migración v3 → v4: una base v3 con datos de prueba pasa a v4 sin perder filas ni reglas (se repiten pruebas representativas de P1 sobre la base migrada); `editar_perfil` se registra | T |
| P3-12 | Ninguna contraseña, código ni clave aparece en logs, excepciones, mensajes o `toString()`, incluidos los casos que fallan | T |
| P3-13 | `windows-test.yml` pasa cuando el usuario hace push | P |
| P3-14 | El informe documenta los formatos exactos (archivo de claves y de intentos, código), los límites conocidos y la trazabilidad | I |
| P3-15 | Una nota creada a las 22:17 del 25 de diciembre en México (`Clock` con zona `America/Mexico_City`) se entrega con un `Instant` que, convertido a esa zona, da el 25, no el 26 | T |

## Reglas para Claude Code

- Primero la Etapa 0 y el plan; código solo después de la aprobación.
- Si algo del diseño no se puede cumplir o choca con la especificación, parar y preguntar.
- Copiar `DISENO_C4_ACCESO_CLAVES.md` a `docs/` y actualizar «Hito en curso» en `CLAUDE.md`.
- Commits pequeños con el script firmado; sin push.
