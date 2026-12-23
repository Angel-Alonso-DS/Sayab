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
- **No** se puede borrar de memoria: el `String` que devuelve `PasswordField.getText()` (y el texto que el control guarda internamente), el `String` que exige el driver, las propiedades que conserva la conexión, la sentencia `PRAGMA key`, la memoria nativa de SQLite y las copias internas del JDK (`SecretKeySpec`).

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

## Interfaz (subetapa c)

- Pantallas: acceso (contraseña), agenda semanal y diaria, ficha del paciente (Resumen) y visor de PDF. Menú lateral con tres entradas: Paciente, Agenda y Documento.
- La base se abre y los datos se leen en un `Task`; el PDF se renderiza en otro. Ambos muestran `ProgressIndicator`.
- CalendarFX funciona con JavaFX 27. Se usan `DetailedWeekView`, `DetailedDayView` y `YearMonthView`, no `CalendarView`, cuya barra trae funciones de edición fuera de alcance. No se sustituyó la biblioteca.
- Capturas en `docs/hitos/capturas/`: `01` a `05` se generan con `nix develop -c ./gradlew screenshots` (`scene.snapshot` a 1280×832). `06` y `07` son capturas reales de la ventana con `grim -T` en Hyprland: flotante a 1280×832 y en mosaico a 950×509.

### Bitácora de interfaz (P0-08)

Una iteración es una ronda de ajustes seguida de un nuevo renderizado, después de la primera versión.

| Pantalla | Iteraciones | Problemas y solución |
|---|---|---|
| Común (menú, cabecera, tema) | 2 | AtlantaFX ya da estilo a `.sidebar` y aparecía una línea: se renombró la clase. Sin negritas en NixOS, porque JavaFX no usa los pesos de una fuente variable (Noto Sans): en Linux se fija DejaVu Sans |
| Agenda | 4 | Ver la lista siguiente |
| Ficha del paciente | 0 propias | `TableView` de AtlantaFX aceptó la guía con CSS en la primera versión |
| Visor de PDF | 0 propias | Sin problemas |
| Acceso | 0 propias | Sin problemas |

Agenda:
1. La primera compilación falló: el constructor de `WeekDayHeaderCell` exige la vista.
2. Separadores de día con ancho 0 y horas con un selector propio (`.time-scale`): resuelto con CSS. Línea roja y fondo de fin de semana del mini calendario: resuelto con CSS.
3. Las líneas de hora tienen un margen de 4 px fijado en Java, imposible de quitar con CSS: se ocultan y se dibujan con un fondo repetido.
4. En la vista de día, la columna de horas no coincidía con la cuadrícula: CalendarFX estira una y no la otra. Se fija la altura de hora y la altura máxima en Java.
5. La captura real en mosaico mostró botones reducidos a «…» y líneas con huecos: botones sin encogimiento y tamaño mínimo de ventana (1100×700).

El CSS solo no bastó: los problemas 3 y 4 obligaron a leer el código fuente de CalendarFX y dependen de detalles internos que pueden cambiar entre versiones.

**Avisos de CSS.** La prueba inicial con `CalendarView` y AtlantaFX emitía `Could not resolve '-fx-text-background-color'` (62 avisos) y `ClassCastException: String cannot be cast to Paint` en los botones de su barra (6) y en el buscador de GemsFX (1). Las pantallas actuales no emiten ninguno: no usan esos componentes y `theme.css` define los colores que CalendarFX espera del tema por defecto. La causa exacta de las `ClassCastException` **no se diagnosticó**.

**Abierto:**
- Por debajo de 1100×700 el contenido se recorta. Un gestor en mosaico ignora el tamaño mínimo. En pantallas de menos de 832 px de alto no está probado.
- La cita cancelada se ve igual que las demás en la cuadrícula. El diseño no define cómo mostrarla.
- El bloqueo de edición de CalendarFX (doble clic, arrastre, menú contextual) no tiene prueba automatizada.

### Diferencias con el diseño oficial (para P0-06)

- Sin buscador, filtro ni «Agendar cita»: son funciones fuera de P0.
- Menú con «Paciente» y «Documento», que no están en el diseño; sin Inicio, Perfil, Configuración ni Cerrar sesión.
- Las citas duran 30 minutos y ocupan media fila. En la semana se muestra solo «Prueba NN» porque el nombre completo no cabe.
- El texto marfil sobre el gris de las citas, tomado del diseño, tiene un contraste aproximado de 2:1. Conviene revisarlo en la fase de diseño.
- Tipografía distinta: DejaVu Sans en Linux; en Windows será la del sistema (**sin verificar**).

## Para el diseño C5

Los archivos temporales del respaldo deben crearse en una carpeta **local**, no en la carpeta destino, que puede estar sincronizada con la nube. Hoy `create` y `verify` crean `.sayab-backup-*` y `.sayab-verify-*` junto al archivo: contienen la base cifrada y el respaldo cifrado, nunca texto en claro, pero la nube podría subirlos a medias. Al moverlos a otro volumen, el renombrado atómico final dejará de ser posible y habrá que rediseñar ese paso.

## Límites

- Los documentos quedan en claro en la carpeta de documentos (frente a RNF-02).
- Verificar y restaurar cargan el respaldo completo en memoria.
- Los registros de bibliotecas que usan SLF4J se descartan, porque no hay proveedor.
- Probado solo en Linux (NixOS).
