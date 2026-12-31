# Diseño C4 — Acceso, claves y recuperación

**Versión:** 0.2 · **Fecha:** 25-dic-2026 · **Cambios:** U-C4-1 a U-C4-5 aprobadas (D-029); el contador de intentos va en un archivo aparte (§4).
**Requisitos:** RQ-30, RQ-32, RQ-33, RQ-34 (accesos), RQ-37 (clave del respaldo fuera del equipo), RQ-41, RNF-02, RNF-03 · **Riesgo:** R-02 (pérdida de la clave = pérdida total)
**Estado:** U-C4-1 a U-C4-5 **Aprobadas** (D-029). Lo demás son decisiones técnicas del orquestador, reversibles mientras no haya datos reales.

## 1. Restricciones y supuestos

| Tipo | Contenido |
|---|---|
| Dato confirmado | Una usuaria y un equipo con Windows 11, sin Internet obligatorio (D-012, D-023). Ella misma hace los respaldos, en OneDrive (F2-P6); sobre la restauración respondió «no lo sé, supongo que yo». |
| Dato confirmado | Ya existe el cifrado de la base (SQLite3MC, ChaCha20, KDF de 600 000 iteraciones) y el del respaldo (AES-256-GCM con PBKDF2, P0). Hoy ambos usan directamente la contraseña. |
| Restricción | Sin cifrado no hay recuperación (R-02); sin recuperación aprobada no hay cifrado (RNF-02). |
| Restricción | Ni la contraseña ni la clave pueden aparecer en logs, archivos temporales o mensajes (RNF-03). |
| Supuesto | La doctora no tiene conocimientos técnicos: cada paso debe poder hacerse sin ayuda. |
| Sin verificar | Si `sqlite-jdbc` (SQLite3MC) acepta una clave en bruto (hexadecimal) sin pasar por su KDF. El diseño funciona igual si no la acepta (§3). |

## 2. Qué protege y qué no

**Protege contra:**
- el robo o la pérdida de la computadora o del disco;
- una copia de la base o de los documentos fuera de Sayab;
- el acceso de terceros a un respaldo guardado en OneDrive.

**No protege contra:**
- un programa malicioso en la computadora mientras Sayab está abierto;
- alguien que conozca la contraseña;
- alguien que use la computadora mientras la sesión está desbloqueada (por eso existe el bloqueo por inactividad).

**Complemento recomendado, fuera de Sayab:** contraseña de Windows y cifrado de dispositivo o BitLocker en su equipo. Es un consejo para la doctora, no una función del programa.

## 3. Modelo de claves (sobres)

1. **Clave de datos (CD):** 256 bits aleatorios, creados una sola vez en el primer arranque. No cambian al cambiar la contraseña. De ella se derivan, con HKDF-SHA256 y etiquetas distintas:
   - la clave de la base;
   - la clave de los documentos;
   - la clave de los respaldos.
2. La CD se guarda **solo envuelta** (AES-256-GCM) en un archivo de claves junto a la base (`sayab.keys`), en dos sobres:
   - **sobre de contraseña:** clave derivada de la contraseña con PBKDF2-HMAC-SHA256 (600 000 iteraciones, sal propia);
   - **sobre de recuperación:** clave derivada del **código de recuperación** (§5), con la misma derivación y otra sal.
3. **Base:** se abre con la clave derivada de la CD. Si SQLite3MC acepta una clave en bruto, se le pasa así; si no, se le pasa como texto de alta entropía y se conserva su KDF. En ambos casos la contraseña ya no llega al driver.
4. **Cambiar la contraseña** solo vuelve a envolver la CD: es instantáneo y no hay que recifrar la base.
5. **Documentos (RNF-02, RNF-08):** cada archivo se cifra en disco con AES-256-GCM y la clave de documentos, y lleva su hash. Para verlo se descifra **en memoria**; nunca se escribe en un temporal. Esto refuerza el visor dentro del programa (RQ-27).
6. **Respaldos (detalle en C5):** el respaldo lleva dentro los dos sobres de la CD y se cifra con la clave de respaldos. Se puede restaurar en otra computadora con la contraseña vigente al hacerlo **o** con el código de recuperación.
7. **Archivo de claves:** si se daña o se borra, la base es irrecuperable en ese equipo, pero no se pierde nada si hay un respaldo, porque cada respaldo lleva los sobres. Sayab guarda dos copias locales del archivo de claves y verifica ambas al abrir.

## 4. Acceso

- **Primer arranque (RQ-41):**
  1. Nombre y cédula profesional de la médica.
  2. Usuario y contraseña.
  3. Mostrar el código de recuperación y confirmarlo.
  4. Crear la base.
  
  El perfil existe antes de cualquier registro en la bitácora (resuelve H4).
- **Inicio de sesión (RQ-32):** usuario y contraseña (U-C4-3).
- **Intentos fallidos:**
  - Tras 5 fallos seguidos, una espera creciente (30 s, 1 min, 2 min…).
  - Mientras la base está cerrada no se puede escribir en ella, así que los fallos se cuentan en un archivo aparte, sin secretos (`sayab.attempts`), para no reescribir el archivo de claves en cada intento, y se registran en la bitácora como `acceso_fallido` en el siguiente acceso correcto.
  - La espera es una molestia para un intruso, no una barrera: quien copie los archivos puede intentar sin límite. La barrera real es la derivación lenta más una contraseña larga.
- **Bloqueo por inactividad:** tras N minutos sin uso (U-C4-4), la pantalla se bloquea y pide la contraseña. La base sigue abierta para no perder un borrador, y los fallos en esta pantalla sí se registran al momento.
- **Política de contraseña:** mínimo 10 caracteres, sin reglas de combinación y con frases permitidas. Se rechaza si coincide con el usuario, el nombre o una lista corta de contraseñas comunes.
- **Memoria:** la contraseña se maneja como `char[]` y se limpia después de usarla. Límite conocido: el driver recibe la clave como `String` y Java no permite borrarla de la memoria. Se documenta.

## 5. Recuperación (RQ-33, RQ-37)

- **Código de recuperación:** 25 caracteres en Crockford Base32, en 5 grupos de 5 (por ejemplo `7KQ2M-…`), unos 125 bits.
  - Se muestra **una sola vez** en el primer arranque y se confirma tecleando dos grupos al azar.
  - Se puede regenerar desde la configuración con la contraseña. El código anterior deja de abrir la base actual, pero los respaldos ya hechos siguen abriéndose con el código anterior; Sayab lo advierte.
- **Si olvida la contraseña:** «¿Olvidó su contraseña?» → código de recuperación → contraseña nueva. Se registra en la bitácora.
- **Si pierde la contraseña y el código, no hay forma de recuperar los datos**, ni para el desarrollador. Es la consecuencia directa de cifrar, y la doctora debe saberlo por escrito antes de usar Sayab con pacientes reales.
- **Dónde guardar el código (U-C4-2):** en papel, en un lugar seguro y separado de la computadora. No se guarda en la computadora ni en OneDrive junto al respaldo, porque se anularía la protección.

## 6. Alternativas descartadas

| Alternativa | Por qué no |
|---|---|
| Preguntas de seguridad | Respuestas adivinables o investigables; no tienen entropía. |
| Copia de la clave atada a la cuenta de Windows (DPAPI) | Se pierde con la computadora o al reinstalar Windows, justo el caso que importa. Además requiere JNA (dependencia nueva). Podría añadirse después como comodidad, no como recuperación. |
| Que el desarrollador custodie la clave o el código | Le da acceso a todos los datos de pacientes y lo convierte en encargado del tratamiento (LFPDPPP): revisión jurídica (U-F). Ver U-C4-2. |
| Argon2id en lugar de PBKDF2 | Resiste mejor los ataques con GPU, pero requiere Bouncy Castle (dependencia nueva). Con 600 000 iteraciones y 10 caracteres mínimos, PBKDF2 es aceptable. Se puede cambiar el sobre más adelante sin recifrar la base. |
| Sin cifrado | Contraviene RNF-02 y deja expuestos los respaldos en la nube. |

## 7. Decisiones del usuario

| ID | Decisión | Recomendación |
|---|---|---|
| U-C4-1 | Mecanismo de recuperación | Código de recuperación (§5) |
| U-C4-2 | Quién guarda el código | Solo la doctora, en papel y en un lugar seguro. Opcional: un sobre cerrado con una persona de su confianza. **No** el desarrollador. |
| U-C4-3 | «Usuario» del inicio de sesión (RQ-32) | Se define en el primer arranque y la pantalla lo muestra ya escrito: ella solo teclea la contraseña. Se cumple con usuario y contraseña; la lectura de NOM-024 6.6.3 se confirma en U-F. |
| U-C4-4 | Minutos de inactividad para bloquear | 10 minutos, fijo (RQ-31 no admite más opciones). Confirmar con la doctora en el Formulario 3 (V3-3). |
| U-C4-5 | Cifrar también los documentos en disco | Sí (RNF-02) |

## 8. Cambios que implica

- **Esquema:**
  - acciones nuevas en `registro_actividad`: `cambiar_contrasena`, `recuperar_acceso`, `regenerar_codigo` y `editar_perfil` (pendiente de D-028);
  - columna `usuario` en `usuario`;
  - versión 4 del esquema, con el mecanismo de migración que se defina.
- **Código:** módulo de claves (CD, sobres, HKDF, archivo de claves), cambio de `Database` para recibir la clave derivada, perfil con usuario, contador de intentos, bloqueo.
- **Respaldo (C5):** formato v2 con los sobres dentro; restaurar con contraseña o código.
- **Documentos:** cifrado por archivo (hito de documentos).
- **Primera comprobación técnica:** si SQLite3MC acepta una clave en bruto, y el costo de abrir la base con la clave derivada.

## 9. Propuesta de hitos

- **P3 — Claves y acceso:** §3 a §5 sin interfaz, con pruebas (incluida la restauración de sobres), esquema v4 y migración v3 → v4.
- **C5 / P4 — Respaldo v2** para OneDrive.
- **P5 — Documentos cifrados en disco.**
