# Hito P0 — Informe de cierre

**Rama:** `poc-javafx` · **Estado:** implementación completa y correcciones aplicadas. Pendientes del usuario: P0-06 (capturas en Windows) y P0-11 (memoria, apertura y pantalla en Windows).

La decisión sobre el stack la toma el usuario después de esas pruebas.

## 1. Versiones exactas y verificación

| Componente | Versión | Verificación |
|---|---|---|
| nixpkgs | `nixos-26.11`, rev. `1fbe61b` | `flake.lock` |
| JDK en NixOS | 25.0.5.1+2 | `java -version` en el devShell |
| JDK en Windows | 25 (Temurin, `actions/setup-java`) | La versión exacta aparecerá en el log del workflow |
| Gradle | 9.9.4 (wrapper con SHA-256) | [services.gradle.org](https://services.gradle.org/versions/current) |
| JavaFX | 27.0.1.1 (`base`, `graphics`, `controls`, `fxml`, `swing`) | [Maven Central](https://repo1.maven.org/maven2/org/openjfx/javafx-controls/maven-metadata.xml); `javafx.runtime.version` en ejecución |
| AtlantaFX | 3.0.0 | [README](https://github.com/mkpaz/atlantafx): Java 25+ y JavaFX 27+ |
| CalendarFX | `com.calendarfx:view` 12.2.0 (compilado para Java 21 y JavaFX 23) | [POM padre](https://repo1.maven.org/maven2/com/calendarfx/calendar/12.2.0/calendar-12.2.0.pom) |
| sqlite-jdbc (Willena) | 3.53.4.0 | [Maven Central](https://repo1.maven.org/maven2/io/github/willena/sqlite-jdbc/maven-metadata.xml) |
| PDFBox | 3.0.8 | [Maven Central](https://repo1.maven.org/maven2/org/apache/pdfbox/pdfbox/maven-metadata.xml) |
| JUnit | 5.14.5 | [Maven Central](https://repo1.maven.org/maven2/org/junit/junit-bom/maven-metadata.xml). Existe la 6.x; se sigue `CLAUDE.md` (JUnit 5) |
| WiX | 5.0.2 (`wix`, `Util.wixext`, `UI.wixext`) | [NuGet](https://api.nuget.org/v3-flatcontainer/wix/index.json). Se fija porque WiX 7 [exige aceptar el OSMF EULA](https://docs.firegiant.com/wix/osmf/) y `jpackage` documenta soporte hasta [WiX 5](https://bugs.openjdk.org/browse/JDK-8333576) |
| Acciones de GitHub | `checkout` v7, `setup-java` v6, `upload-artifact` v7, `gradle/actions` v6 | Fijadas por SHA en el workflow |

Cambios respecto al plan: se declaran `javafx-fxml` y `javafx-swing`, que CalendarFX arrastraba en versión 17 y sin binario de plataforma.

## 2. Estado de los criterios

Evidencia automática: `nix develop -c ./gradlew check` → `BUILD SUCCESSFUL`, 32 pruebas, 0 fallos, 0 omitidas (NixOS, con sesión gráfica). En Windows, `check` pasó en la [ejecución #3](https://github.com/Angel-Alonso-DS/Sayab/actions/runs/51699341449) de Actions sobre `4879b5b`: 32 pruebas, 0 fallos, con `AgendaReadOnlyTest` ejecutada (recuento reportado por el usuario).

| ID | Estado | Evidencia |
|---|---|---|
| P0-01 | **Cumplido** (Linux; Windows en `4879b5b`) | `DatabaseTest.p001*` y `BackupTest.p001BackupFileHasNoPlaintext`: clave correcta, incorrecta, vacía y sin clave; sin texto en claro en la base, `-wal`, `-shm` ni `.sayabbak`, con pruebas de control |
| P0-02 | **Cumplido** (Linux; Windows en `4879b5b`) | `DatabaseTest.p002*`: esquema idéntico byte a byte, todos sus objetos presentes y claves foráneas activas |
| P0-03 | **Cumplido** (Linux; Windows en `4879b5b`) | `DatabaseTest.p003*`: la cerrada rechaza `UPDATE`, `DELETE`, `REPLACE` y `ON CONFLICT`; la abierta los admite |
| P0-04 | **Cumplido** (Linux; Windows en `4879b5b`) | `BackupTest.p004*`: verificación, alteración de cabecera y contenido, truncado, manifiesto, restauración y rechazo de directorio no vacío |
| P0-05 | **Cumplido** (Linux; Windows en `4879b5b`) | `LoggingTest`: ni contraseña ni textos de prueba en `java.util.logging`, salidas, log ni mensajes de excepción |
| P0-06 | **Pendiente de capturas en Windows** | Capturas `01` a `07`, generadas en Linux y revisadas por el usuario al cerrar la subetapa c. Diferencias con el diseño en la sección 3 |
| P0-07 | **Cumplido** | El usuario comprobó en NixOS que el PDF se ve dentro de la app. Captura `05` |
| P0-08 | **Cumplido** | Bitácora en la sección 3 |
| P0-09 | **Cumplido** | El usuario repitió la prueba con ratón real en NixOS (doble clic, arrastre y clic derecho, sobre cita y espacio vacío, en Semana y Día): sin diálogos ni cambios. El defecto que halló antes está en la sección 3 |
| P0-10 | **Cumplido** | `windows-package` en verde por push: [ejecución #1](https://github.com/Angel-Alonso-DS/Sayab/actions/runs/51266783391) (`dfd5a82`) y [ejecución #3](https://github.com/Angel-Alonso-DS/Sayab/actions/runs/51699341449) (`4879b5b`, 2026-12-25 01:08 UTC) |
| P0-11 | **Parcial**: pendiente del usuario | Tamaños (reportados por el usuario): app-image 117,0 MB descomprimido y 63,8 MB en zip; MSI 59,6 MB. Apertura de la base en NixOS: 534 ms. Faltan memoria, apertura en Windows y pantalla (sección 6) |

## 3. Bitácora de interfaz

Una iteración es una ronda de ajustes seguida de un nuevo renderizado, después de la primera versión.

| Pantalla | Iteraciones | Problemas y solución |
|---|---|---|
| Común (menú, cabecera, tema) | 2 | AtlantaFX ya da estilo a `.sidebar` y aparecía una línea: se renombró la clase. Sin negritas en NixOS, porque JavaFX no usa los pesos de una fuente variable (Noto Sans): en Linux se fija DejaVu Sans |
| Agenda | 5 | Ver la lista siguiente |
| Ficha del paciente | 0 propias | `TableView` de AtlantaFX aceptó la guía con CSS en la primera versión |
| Visor de PDF | 0 propias | Sin problemas |
| Acceso | 0 propias | Sin problemas |

Agenda:
1. (Antes del primer renderizado; no cuenta como iteración) La compilación falló: el constructor de `WeekDayHeaderCell` exige la vista.
2. Separadores de día con ancho 0 y horas con un selector propio (`.time-scale`): resuelto con CSS. Línea roja y fondo de fin de semana del mini calendario: resuelto con CSS.
3. Las líneas de hora tienen un margen de 4 px fijado en Java, imposible de quitar con CSS: se ocultan y se dibujan con un fondo repetido.
4. En la vista de día, la columna de horas no coincidía con la cuadrícula: CalendarFX estira una y no la otra. Se fija la altura de hora y la altura máxima en Java.
5. La captura real en mosaico mostró botones reducidos a «…» y líneas con huecos: botones sin encogimiento y tamaño mínimo de ventana (1100×700).
6. (Auditoría, AUDP0-01) Con la ventana baja, la tarde quedaba fuera de alcance: los contenedores no se encogían. Se permite que se encojan, las horas se desplazan con la rueda y con barra, y la columna derecha se desplaza aparte.

El CSS solo no bastó: los problemas 3 y 4 obligaron a leer el código fuente de CalendarFX y dependen de detalles internos que pueden cambiar entre versiones.

**Avisos de CSS.** La prueba inicial con `CalendarView` y AtlantaFX emitía `Could not resolve '-fx-text-background-color'` (62 avisos) y `ClassCastException: String cannot be cast to Paint` en los botones de su barra (6) y en el buscador de GemsFX (1). Las pantallas actuales no emiten ninguno: no usan esos componentes y `theme.css` define los colores que CalendarFX espera del tema por defecto. La causa exacta de las `ClassCastException` **no se diagnosticó**.

**Abierto:**
- Por debajo de 1100×700 las horas y la columna derecha se desplazan en vertical, pero a lo ancho los nombres de las citas se cortan («Prueba»). Un gestor en mosaico ignora el tamaño mínimo y puede recortar por la derecha. Si la pantalla es menor que 1280×832, la ventana se maximiza.
- La cita cancelada se ve igual que las demás en la cuadrícula. El diseño no define cómo mostrarla.
- `AgendaReadOnlyTest` comprueba el bloqueo de edición con eventos simulados (doble clic, arrastre y clic derecho, sobre cita y espacio vacío, en Semana y Día). No sustituye la prueba con ratón real. Necesita pantalla: sin ella se omite, y abre una ventana unos segundos durante `check`.

**Defecto P0-09 (agenda de solo lectura).** El doble clic en un espacio vacío abría «No se puede crear un nuevo evento…», y un arrastre abría un diálogo por cada movimiento del ratón. Causa: `DateControl.createEntryAt` busca un calendario escribible **antes** de llamar a la fábrica y, si no hay, muestra la alerta. Solución con API pública: `setDefaultCalendarProvider` devuelve un calendario de solo lectura, con lo que la creación se abandona en silencio.

### Diferencias con el diseño oficial (para P0-06)

- Sin buscador, filtro ni «Agendar cita»: son funciones fuera de P0.
- Menú con «Paciente» y «Documento», que no están en el diseño; sin Inicio, Perfil, Configuración ni Cerrar sesión.
- Las citas duran 30 minutos y ocupan media fila. En la semana se muestra solo «Prueba NN» porque el nombre completo no cabe.
- El texto marfil sobre el gris de las citas, tomado del diseño, tiene un contraste aproximado de 2:1. Conviene revisarlo en la fase de diseño.
- Tipografía distinta: DejaVu Sans en Linux; en Windows será la del sistema (**sin verificar**).

## 4. Problemas en NixOS y en Windows

### NixOS
- Los binarios de JavaFX de Maven necesitan GTK 3, GL y X11 en `LD_LIBRARY_PATH`; lo define `flake.nix`. nixpkgs solo ofrece OpenJFX 25.
- JavaFX corre sobre XWayland.
- Sin negritas con la fuente variable Noto Sans; en Linux se usa DejaVu Sans (`theme-linux.css`), que debe estar instalada.
- En un gestor en mosaico la ventana puede quedar por debajo del tamaño mínimo.
- La ventana se pone negra un instante al redimensionar. El usuario indica que en el Windows de la doctora no ocurre.
- Avisos al arrancar: «Unsupported JavaFX configuration» (JavaFX en el classpath) y SLF4J sin proveedor.

### Windows
La ejecución #3 (`4879b5b`) pasó `check`; las ejecuciones generan el app-image y el MSI con WiX 5.0.2. **Sin verificar:** el uso de la app en Windows 11.
- El MSI instala sin asistente ni aviso final. Queda para el hito del instalador.
- El instalador no está firmado: se espera una advertencia de SmartScreen y pide permisos de administrador.
- `workflow_dispatch` solo muestra el botón manual cuando el archivo está en la rama por defecto; el disparo real es el push.

## 5. Supuestos

**Verificados (en Linux):** el driver cifra la base, `-wal` y `-shm`; el esquema v2 se aplica sin cambios; la copia del archivo cifrado funciona sin la API de respaldo; CalendarFX funciona con JavaFX 27; el runtime reducido incluye lo necesario y da fechas en español.

**Verificados en Windows (runner, `4879b5b`):** `check` (incluye P0-01 a P0-05) y el empaquetado. **Sin verificar:** uso en Windows 11 (tipografía, escala de pantalla, memoria y tiempo de apertura); el equipo y la resolución de la doctora; que el bloqueo de edición resista la interacción con ratón real en Windows.

## Riesgos

1. **Detalles internos de CalendarFX** (iteraciones 3 y 4): las líneas de hora se sustituyen por un fondo que repite la altura de hora fijada en Java, y la altura máxima de las vistas compensa que CalendarFX estire la cuadrícula y no la columna de horas. Una actualización de la biblioteca puede romperlo sin error de compilación; hay que revisar las capturas en cada cambio de versión.
2. **Pantallas pequeñas:** a 1366×768 con 125 % la simulación en Linux muestra de 7:00 a 12:00 y hay que desplazarse para ver el resto (`08`, `09`, `10`). Sin comprobar en Windows.
3. **CalendarFX** está compilado para JavaFX 23; funciona con 27, sin garantía de su autor para esa versión en lo revisado.
4. **Documentos en claro** en disco (frente a RNF-02).
5. **Inmutabilidad limitada** del esquema v2 (ver abajo).

## 6. Pasos para el usuario

### P0-07 y P0-09 (NixOS)
1. `nix develop -c ./gradlew run`
2. Escribir una contraseña de prueba y pulsar «Crear base de prueba».
3. En «Agenda», alternar Semana y Día; en ambas vistas, hacer doble clic, arrastrar y hacer clic derecho sobre una cita y sobre un espacio vacío. No debe aparecer ningún diálogo ni menú, ni cambiar nada.
4. En «Documento», confirmar que se ve el PDF.

Datos en `build/poc-data/`; `./gradlew clean` los borra.

### P0-10
1. `git push origin poc-javafx`
2. En GitHub, pestaña **Actions** → `windows-package` → la ejecución del push.
3. Confirmar en verde «Test on Windows». Si falla, descargar el artefacto `test-reports`.
4. Descargar `sayab-app-image` y `sayab-installer` (hay que tener sesión iniciada). El resumen de la ejecución muestra los tamaños.

Si solo falla el instalador, el app-image ya estará subido.

### P0-11 (Windows 11)
**Instalar**
1. Extraer el artefacto `sayab-installer` y ejecutar el `.msi`. Si SmartScreen avisa: «Más información» → «Ejecutar de todas formas».
2. Abrir «Sayab» desde el menú Inicio, crear la base con una contraseña de prueba y cerrar la app.

**Tiempo de apertura**

3. Abrir y cerrar la app tres veces, escribiendo la contraseña cada vez.
4. Abrir `%USERPROFILE%\SayabPoC\logs\sayab.log` y anotar las tres líneas `Database open took N ms`.

**Memoria**

5. Abrir la app, dejar la **Agenda** en vista semanal y esperar un minuto.
6. Abrir el Administrador de tareas → **Detalles** y sumar la columna «Memoria (espacio de trabajo privado activo)» de **todos** los procesos `Sayab.exe` (puede haber más de uno). En **Procesos**, el total del grupo «Sayab» debe aproximarse a esa suma.

**Tamaños**

7. En las propiedades del `.msi`, anotar su tamaño.
8. Anotar el tamaño de `Sayab-app-image.zip` y, tras extraerlo, el de la carpeta `Sayab`.

**Pantalla**

9. Anotar la resolución y la escala nativas (Configuración → Sistema → Pantalla), abrir la app y capturar con `Win+Shift+S`.
10. Cambiar a **1366×768** y escala **125 %**, reiniciar la app y capturar. En «Agenda», girar la rueda sobre las horas hasta las 18:00, en Semana y en Día, y capturar. Anotar: si la ventana cabe, si se llega a las 18:00, si aparecen «…» y si se puede usar el menú.
11. Restaurar la configuración original.

Para repetir desde cero: cerrar la app y borrar `%USERPROFILE%\SayabPoC`. Las citas quedan en la semana en que se creó la base.

## 7. Detalle técnico

### Cifrado de la base

| Parámetro | Valor |
|---|---|
| Biblioteca | `io.github.willena:sqlite-jdbc` 3.53.4.0 (SQLite3 Multiple Ciphers) |
| Cifrado | ChaCha20-Poly1305 (sqleet), etiqueta de 16 bytes por página |
| Derivación de clave | PBKDF2-HMAC-SHA256, 600 000 iteraciones (`setKdfIter`; el valor por defecto es 64 007), sal de 16 bytes en los primeros bytes del archivo |
| Ajustes | `SQLiteMCChacha20Config.getDefault().setKdfIter(600000)`: `legacy=0`, `legacy_page_size=4096`, sin cabecera en claro configurada |
| Por conexión | `PRAGMA foreign_keys=ON` y `PRAGMA recursive_triggers=ON`. La base se crea en modo WAL |

Fuente: [documentación del cifrado](https://utelle.github.io/SQLite3MultipleCiphers/docs/ciphers/cipher_chacha20/) y código fuente del driver.

**Entrega de la clave al driver:** `SQLiteMCChacha20Config.getDefault().setKdfIter(600000).withKey(String).build().createConnection(url)`. El driver ejecuta `PRAGMA key = '…'` y duplica las comillas simples. Con clave vacía no cifra, por eso Sayab la rechaza.

### Cifrado del respaldo (`.sayabbak`, formato 1)

`"SAYABBAK"` (8 bytes) · versión (2) · iteraciones (4) · sal (16) · nonce (12) · texto cifrado y etiqueta.

- AES-256-GCM; clave con PBKDF2-HMAC-SHA256, 600 000 iteraciones; sal y nonce aleatorios en cada respaldo.
- Los 42 bytes de cabecera van como datos autenticados (AAD). Al leer, se rechazan menos de 600 000 o más de 2 000 000 iteraciones.
- Dentro va un ZIP sin compresión con la base (además cifrada), los documentos y `manifest.txt` con los SHA-256. El ZIP en claro no se escribe en disco.
- Copia de la base: `wal_checkpoint(TRUNCATE)`, cierre, comprobación de que no queda `-wal`, copia y apertura de la copia con la contraseña. No hizo falta la API de respaldo de SQLite.
- La contraseña es la misma de la base. **Provisional** (diseño C4 pendiente).

### Manejo de la contraseña

- `char[]` en la API de Sayab y en PBKDF2 (`PBEKeySpec.clearPassword`; los bytes derivados se ponen a cero).
- **No** se puede borrar de memoria: el `String` que devuelve `PasswordField.getText()` (y el texto que el control guarda internamente), el `String` que exige el driver, las propiedades que conserva la conexión, la sentencia `PRAGMA key`, la memoria nativa de SQLite y las copias internas del JDK (`SecretKeySpec`).

### Tiempo de apertura de la base

Medición puntual en NixOS, AMD Ryzen 5 7235HS, datos ficticios, 3 ejecuciones en JVM nueva con 11 aperturas y cierres cada una:

| Medida | Resultado |
|---|---|
| Primera apertura de la JVM (incluye cargar el driver) | 442–464 ms |
| Aperturas siguientes (mediana) | 227–230 ms |
| Respaldo completo con verificación | 1,09–1,10 s |

La interfaz debe abrir la base fuera del hilo de JavaFX. La app registra en su log cada apertura de una base existente (`Database open took N ms`). **Pendiente:** medirla en Windows 11 (P0-11). En la app, en NixOS, el usuario registró 534 ms.

### Hallazgo corregido: `REPLACE` eludía la inmutabilidad

Con `recursive_triggers=OFF` (valor por defecto), `INSERT OR REPLACE` y `REPLACE INTO` sustituyen una consulta **cerrada**, porque SQLite no dispara los triggers de borrado al reemplazar. Sayab activa `PRAGMA recursive_triggers=ON` en cada conexión (aprobado). Las pruebas P0-03 cubren `INSERT OR REPLACE`, `REPLACE INTO`, `INSERT … ON CONFLICT DO UPDATE` y `UPDATE OR REPLACE`, con una prueba de control sin el ajuste.

### Limitaciones conocidas del esquema v2 (no se corrigen en P0)

- `signos_vitales`, `notas_correccion` y `documentos` ligados a una consulta cerrada **no están protegidos** por triggers: admiten cambios y borrado.
- Los triggers protegen contra errores de la aplicación, **no contra quien tenga la contraseña** y edite la base con otra herramienta: puede dejar `recursive_triggers` desactivado o eliminar los triggers.

### Interfaz

- Pantallas: acceso (contraseña), agenda semanal y diaria, ficha del paciente (Resumen) y visor de PDF. Menú lateral con tres entradas: Paciente, Agenda y Documento.
- La base se abre y los datos se leen en un `Task`; el PDF se renderiza en otro. Ambos muestran `ProgressIndicator`.
- CalendarFX funciona con JavaFX 27. Se usan `DetailedWeekView`, `DetailedDayView` y `YearMonthView`, no `CalendarView`, cuya barra trae funciones de edición fuera de alcance. No se sustituyó la biblioteca.
- Capturas en `docs/hitos/capturas/`: `01` a `05` se generan con `nix develop -c ./gradlew screenshots` (`scene.snapshot` a 1280×832). `06` y `07` son capturas reales de la ventana con `grim -T` en Hyprland: flotante a 1280×832 y en mosaico a 950×509. `08` a `10` son una **simulación** en Linux del tamaño que deja Windows a 1366×768 con escala de 125 %: semana al abrir, semana desplazada y día desplazado. `./gradlew screenshots` falla si las 18:00 no se alcanzan.

### Para el diseño C5

- Los archivos temporales del respaldo deben crearse en una carpeta **local**, no en la carpeta destino, que puede estar sincronizada con la nube. Hoy `create` y `verify` crean `.sayab-backup-*` y `.sayab-verify-*` junto al archivo: contienen la base cifrada y el respaldo cifrado, nunca texto en claro, pero la nube podría subirlos a medias.
- **La restauración crea los documentos en claro junto al destino** (AUDP0-08), en `.sayab-restore-*`, antes de darles su nombre final. Si la carpeta que contiene el destino está sincronizada, la nube puede subirlos.
- El respaldo se publica sin sobrescribir, con un enlace duro. Si los temporales pasan a otro volumen, o el destino no admite enlaces (exFAT), se copia con creación exclusiva: no sobrescribe, pero no es atómico.

### Otros límites
- Verificar y restaurar cargan el respaldo completo en memoria.
- Los registros de bibliotecas que usan SLF4J se descartan, porque no hay proveedor.
