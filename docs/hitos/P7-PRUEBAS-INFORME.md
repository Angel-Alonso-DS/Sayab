# P7 — Pruebas técnicas previas: PDF, imágenes y volumen

Rama `hito/p7-pruebas-tecnicas`, desde `origin/main` (`e8d1c4b`, con P6b ya integrado). Todos los datos fueron ficticios, se generaron en una carpeta temporal propia (`SAYAB_HOME`) y se borraron al terminar.

## 1. Resumen

| Tema | Conclusión |
|---|---|
| PDFBox 3.0.8 | Sirve. Primera página en menos de 0.5 s desde memoria; entra en el runtime reducido sin módulos nuevos; +3.8 MB. |
| Archivos temporales | Con la configuración por omisión **escribe dos** (caché de imágenes y caché de fuentes). Con los dos ajustes de §3.2, ninguno. |
| Registro | Bajar a `WARNING` **no basta**: los avisos citan contenido del PDF. Se registra el aviso sin su texto. |
| Orientación EXIF | Resuelta con un lector propio; probada con 1, 3, 6 y 8. |
| OneDrive gratuito (5 GB) | **No alcanza** con documentos: se llena en el mes 8 (10 por semana) o en el mes 4 (30 por semana). Microsoft 365 (1 TB) sobra. |
| Operaciones de más de 1 s | El Inicio (descifra todos los documentos en cada carga), el respaldo y la restauración. Las consultas a la base, ninguna. |

## 2. Equipo y método

- AMD Ryzen 5 7235HS (8 hilos), 15 GB de RAM, SSD NVMe Micron 512 GB, NixOS 26.11, Linux 6.18.70.
- OpenJDK 25.0.5.1 (nix). JavaFX 27.0.1.1 sin pantalla (`Headless`, `prism.order=sw`).
- **Nada se midió en Windows 11 ni en la computadora de la doctora.** La caché de disco del sistema estaba caliente y no hay antivirus: las cifras son optimistas.
- Herramientas, reutilizables, en el código de prueba (no van en la aplicación): `app.sayab.perf.{PdfSamples, PdfFiles, PdfProbe, VolumeData}` y `app.sayab.ui.VolumeMeasure`. Se ejecutan con la tarea `perf`:

```
nix develop -c ./gradlew perf -PperfMain=app.sayab.perf.VolumeData --args="data /ruta/vacia 5"
nix develop -c ./gradlew perf -PperfMain=app.sayab.perf.VolumeData --args="documents /ruta/vacia 480"
nix develop -c ./gradlew perf -PperfMain=app.sayab.ui.VolumeMeasure --args="/ruta/vacia screens"
nix develop -c ./gradlew perf -PperfMain=app.sayab.ui.VolumeMeasure --args="/ruta/vacia backup /otra/ruta folder"
nix develop -c ./gradlew perf -PperfMain=app.sayab.perf.PdfFiles --args="/ruta/pdf 600"
nix develop -c ./gradlew perf -PperfMain=app.sayab.perf.PdfProbe --args="/ruta/pdf/texto.pdf 192"
nix develop -c ./gradlew perf -PperfMain=app.sayab.ui.VolumeMeasure --args="/ruta/vacia read /ruta/pdf/escaneado.pdf"
```

## 3. A. PDFBox (D-050)

### 3.1 Versión, licencia y empaquetado

- `org.apache.pdfbox:pdfbox:3.0.8`, la última estable en Maven Central (`maven-metadata.xml`, 2026-07-15). Trae `pdfbox-io` y `fontbox` 3.0.8 y `commons-logging` 1.4.0. Licencia **Apache 2.0**.
- `jdeps` pide `java.base`, `java.desktop` y `java.logging`: los tres ya están en `APP_MODULES` de `windows-package.yml`. No se cambió el flujo.
- Las mediciones de §3.3 se ejecutaron sobre un runtime `jlink` con esos módulos y opciones, así que el runtime reducido basta para los PDF probados.
- `jpackage` local (Linux), con las mismas opciones que el flujo:

| | Sin PDFBox | Con PDFBox | Diferencia |
|---|---|---|---|
| app-image | 121.8 MB | 125.6 MB | +3.8 MB (+3 %) |
| app-image en `tar.gz -9` | 58.0 MB | 61.6 MB | +3.6 MB |

- **MSI: no medido.** No se genera en Linux; se verá en el resumen de `windows-package` al publicar la rama. Estimación: crecerá unos 3.6 MB.

### 3.2 Sin archivos temporales

`app.sayab.documents.PdfDocument` abre desde `byte[]` con `IOUtils.createMemoryOnlyStreamCache()`. Eso solo no bastó. La prueba detectó:

1. `imageio*.tmp` en el directorio temporal: PDFBox lee los JPEG incrustados con `ImageIO`, que por omisión usa caché en disco. Ajuste: `ImageIO.setUseCache(false)`.
2. `.pdfbox.cache` en la carpeta personal: para sustituir una fuente no incrustada, PDFBox recorre las fuentes del equipo y guarda una lista. Ajuste: un `FontMapper` propio (`BundledFonts`) que usa siempre la Liberation Sans incluida en PDFBox.

**Consecuencia del ajuste 2 (decisión pendiente):** toda fuente no incrustada se dibuja con Liberation Sans. Times o Courier se verán distintas, Symbol y ZapfDingbats pueden salir mal y un PDF en chino, japonés o coreano sin fuentes incrustadas no se leerá. La alternativa es dejar que PDFBox use las fuentes de Windows y escriba su lista en disco (no contiene datos de pacientes).

Prueba `PdfDocumentTest`: otro proceso, con directorio temporal y carpeta personal vacíos salvo una fuente de usuaria (para que haya algo que recorrer), vigila ambos con `WatchService`, de modo que también ve un archivo que se borra al instante; un control confirma que lo ve. Falla si aparece cualquier archivo. Se comprobó que falla al quitar cada ajuste.

### 3.3 Tiempos y memoria

- `escaneado.pdf`: 50.0 MB, 107 páginas carta, cada una un JPEG de 1275 × 1650.
- `texto.pdf`: 1.05 MB, 600 páginas de texto en Helvetica sin incrustar.
- Se tomó **100 % = 96 ppp** y **200 % = 192 ppp** (supuesto).
- Un proceso nuevo por caso, `-Xmx512m`, mediana de 5 ejecuciones. Cada página se dibuja, se convierte a `Image` y se pinta en una ventana. «Primera página» cuenta desde los bytes ya en memoria hasta verla.
- Memoria: montón muestreado cada 2 ms; residente, `VmHWM` del proceso.

| | Escaneado 100 % | Escaneado 200 % | Texto 100 % | Texto 200 % |
|---|---|---|---|---|
| Abrir | 100 ms | 97 ms | 110 ms | 106 ms |
| Primera página | 327 ms | 337 ms | 354 ms | 441 ms |
| Por página, mediana | 68 ms | 63 ms | 22 ms | 56 ms |
| Por página, p95 | 84 ms | 79 ms | 25 ms | 60 ms |
| Por página, máximo | 225 ms | 238 ms | 251 ms | 335 ms |
| Montón antes de abrir | 63 MB | 63 MB | 13 MB | 13 MB |
| Montón, pico | 530 MB | 522 MB | 136 MB | 328 MB |
| Montón tras cerrar y recolectar | 74 MB | 80 MB | 22 MB | 47 MB |
| Residente, pico | 758 MB | 753 MB | 326 MB | 514 MB |

- El pico lo marca sobre todo el límite del montón (basura aún no recogida): con `-Xmx256m` el escaneado a 200 % llegó a 266 MB (residente 479 MB), con 76 ms por página, y no falló.
- El «antes» del escaneado incluye los 50 MB del arreglo.
- Descifrar un documento de 50 MB (`Documents.read`) tarda **0.74 s**: la primera página de uno así llega en **≈1.1 s**.

### 3.4 Registro

- `LibraryLogs` deja `org.apache.pdfbox` y `org.apache.fontbox` en `WARNING`, los desconecta de los manejadores generales y escribe en el registro de Sayab solo `PDF library WARNING [Clase]`.
- Motivo, comprobado al quitarlo: PDFBox emite avisos como `font '<nombre>' not found in resources` o `Missing XObject: <nombre>`, con texto sacado del archivo.
- Prueba `PdfLogTest`: cinco PDF dañados a propósito con una marca que simula contenido. Ni el registro de Sayab ni los manejadores generales contienen la marca, una ruta o `.pdf`.
- `PdfDocument` lanza `DocumentException` con mensaje fijo y sin causa.

### 3.5 Orientación EXIF

`ExifOrientation` lee solo la etiqueta 0x0112 del segmento APP1; no agrega dependencias. JavaFX no la aplica (comprobado). La prueba genera JPG ficticios con orientación 1, 3, 6 y 8 en los dos órdenes de bytes, gira el `ImageView` y comprueba tamaño y posición de cada cuadrante; además somete al lector a archivos truncados y alterados.

### 3.6 Lo que queda para P7

- `PdfDocument` y `ExifOrientation` **no están conectados a la interfaz**.
- Dibujar fuera del hilo de interfaz y limitar los píxeles por página: una página enorme a 200 % puede agotar la memoria (no probado).
- Una página dañada puede salir **en blanco sin error** (así pasó con una imagen inexistente): conviene decidir si se avisa.
- No probados: PDF con contraseña y PDF cifrado con certificado (este último requiere Bouncy Castle, que no se incluyó).
- Las orientaciones en espejo (2, 4, 5 y 7) se muestran sin girar. No se midió la memoria de una foto grande.

## 4. B. Volumen

### 4.1 Datos generados

Todo se llenó **con los servicios de la aplicación**. El encargo suponía que notas y antecedentes no tenían servicio; `Notes` y `History` existen desde P2 (les falta interfaz), y usarlos deja las notas con su hash real. No se escribió SQL de inserción.

| Por año | Supuesto (a ajustar con V3-5) |
|---|---|
| Pacientes nuevos | 600, completos; 5 % termina archivado |
| Citas | 20 al día × 5 días × 48 semanas = 4 800, de **30 min** (con los 50 por omisión no caben en una jornada) |
| Estados | ≈89.6 % con nota, 4 % no se presentó, 5 % cancelada, resto realizada sin nota |
| Notas cerradas | ≈4 300, ≈2 KB; 80 % con signos vitales; 2 % con aclaratoria |
| Antecedentes | 3 por paciente, 30 % con alergia, gineco-obstétricos en mujeres |
| Documentos | 0.5 a 2.5 MB (media 1.5), bytes aleatorios; 10 o 30 por semana × 48 |

Se generó 1 año y 5 años de base. Documentos: **solo 1 año real** (480 y 1 440); 5 años se extrapola, porque generarlos y respaldarlos pasaba del límite de 10 GB. Pico de disco usado: 8.1 GB. Durante la generación se usó `PRAGMA synchronous = OFF`; al medir, no.

| | 1 año | 5 años |
|---|---|---|
| Pacientes / citas / notas | 605 / 5 100 / 4 305 | 3 005 / 24 300 / 21 475 |
| Base de datos | 19.8 MB | 97.9 MB |
| Datos con 10 docs/semana | 754 MB | 3.8 GB (extrapolado) |
| Datos con 30 docs/semana | 2.21 GB | 11.0 GB (extrapolado) |

### 4.2 Operaciones sin documentos (mediana de 7; 5 en el acceso)

| Operación | 1 año | 5 años |
|---|---|---|
| Inicio de sesión (derivación de clave incluida), primero del proceso / mediana | 445 / 154 ms | 450 / 142 ms |
| Abrir la base | 2 ms | 2 ms |
| Pacientes: lista y conteos | 3 ms | 10 ms |
| Buscar por nombre / teléfono | 3 / 5 ms | 12 / 13 ms |
| Conteos | 0.1 ms | 0.3 ms |
| Agenda: semana | 8 ms | 8 ms |
| Agenda: búsqueda «a» (peor caso) | 22 ms | 101 ms |
| Inicio completo | 58 ms | **263 ms** |
| — de ello, borradores pendientes | 49 ms | 238 ms |
| Agendar una cita | 2 ms | 12 ms |
| Notas de un paciente | 1 ms | 1 ms |

### 4.3 Con documentos (1 año real)

| | 10/semana | 30/semana |
|---|---|---|
| Comprobar documentos (en cada carga del Inicio) | 0.84 s | 2.45 s |
| Inicio completo, mediana | 0.95 s | 2.6 s |
| Inicio completo, primera carga del proceso | 6.7 s | 8.6 s |

### 4.4 Respaldo y restauración

| Caso | Tamaño | Crear (incluye verificar) | Restaurar: verificar y extraer | Confirmar |
|---|---|---|---|---|
| 5 años, sin documentos, carpeta + local | 98 MB | 9.2 s | 2.6 s | <0.1 s |
| 1 año, 10/semana, carpeta + local | 754 MB | 16.0 s | 3.7 s | <0.1 s |
| 1 año, 10/semana, solo local | 754 MB | 13.8 s | 3.7 s | <0.1 s |
| 1 año, 30/semana, solo local (límite de disco) | 2.21 GB | 25.3 s | 10.4 s | <0.1 s |
| **5 años, 10/semana (extrapolado)** | 3.8 GB | ≈50 s | ≈20 s | |
| **5 años, 30/semana (extrapolado)** | 11.0 GB | ≈2 min | ≈55 s | |

El respaldo pesa casi lo mismo que los datos: los documentos cifrados no se comprimen. Extrapolación lineal a partir de estas cifras: ≈7.9 s/GB para crear, +2.9 s/GB por la segunda copia y ≈4.6 s/GB para restaurar. Es un piso: con más datos que caché de disco será más lento.

### 4.5 Espacio con la retención completa

La carpeta elegida conserva el último respaldo de cada uno de los 7 últimos días y de cada uno de los 12 últimos meses: 18 archivos en régimen (el del mes en curso coincide con el del último día). Los mensuales antiguos pesan menos porque había menos datos. Con crecimiento lineal de `A` GB al año y `t ≥ 1` años: **total ≈ A × (18t − 5.5)**. Es un cálculo, no una medición.

| En la carpeta de OneDrive | Año 1 | Año 5 | Pasa de 5 GB |
|---|---|---|---|
| Solo base (sin documentos) | 0.25 GB | 1.7 GB | no en 5 años |
| 10 documentos/semana | 9.4 GB | 64 GB | mes 8 |
| 30 documentos/semana | 28 GB | 187 GB | mes 4 |

Además, por lectura del código (`Backups`), **no medido**:

- **Disco de la computadora:** durante un respaldo coexisten datos, copia armada, copia en la carpeta, copia local nueva, dos locales anteriores y una extracción de verificación: ≈7 × los datos (≈26 o ≈77 GB en el año 5), más lo que OneDrive mantenga descargado de la carpeta (hasta las cifras de la tabla si no se liberan con «archivos a petición»).
- **Subida:** cada respaldo es un archivo nuevo y completo, y se hace uno al cerrar. En el año 5 son 3.8 u 11 GB por vez; con 20 Mbit/s de subida (supuesto), 25 o 75 minutos.

## 5. Conclusiones y propuestas (ninguna aplicada)

**¿Cabe en OneDrive gratuito?** No, en cualquiera de los dos escenarios con documentos, desde el primer año. Con Microsoft 365 (1 TB) caben ambos a 5 años.

**¿Algo pasa de 1 s con 5 años?** Sí:

| Operación | 5 años (10 / 30 por semana) |
|---|---|
| Comprobar documentos en el Inicio (extrapolado) | ≈4 / ≈12 s, más en la primera carga |
| Crear respaldo | ≈50 s / ≈2 min |
| Restaurar | ≈20 / ≈55 s |

El Inicio es lo más serio: hay un solo hilo de trabajo, así que mientras comprueba, cualquier otra acción espera.

Propuestas, por orden de efecto:

1. **Inicio sin descifrar todo:** comprobar ahí solo que cada archivo exista y tenga su tamaño, y dejar la comprobación completa al respaldo, que ya la hace. Cambia el alcance de D-037: requiere decisión.
2. **Respaldo que no repita los documentos:** son inmutables; guardar cada uno una sola vez y la base en cada respaldo dejaría la carpeta en ≈5.6 GB (10/semana) o ≈13 GB (30/semana) en el año 5, y la subida diaria en unos 100 MB más lo nuevo. Es un cambio de diseño de C5.
3. **Si no se cambia el formato:** revisar la retención (cada mensual es una copia completa) o contar con Microsoft 365 y disco suficiente.
4. **Índices (migración v7):** probados sobre una copia de la base de 5 años.

| Índice | Consulta | Antes | Después |
|---|---|---|---|
| `notas (creado_en) WHERE estado = 'borrador'` y el mismo en `notas_aclaratorias` | borradores pendientes | 237 ms | 0.07 ms |
| `registro_actividad (accion, entidad_id, fecha)` | fecha de archivado en la lista de archivados | 0.50 ms | 0.14 ms |

El control de traslapes de citas recorre todas las anteriores (≈10 ms en el año 5): no amerita cambio.

## 6. Comprobaciones

- `nix develop -c ./gradlew check --rerun-tasks`: BUILD SUCCESSFUL, **334 pruebas, 0 fallas, 0 omitidas** (327 anteriores y 7 nuevas).
- En Linux, la generación de PDF en pruebas necesita `java.awt.headless=true` (se agregó a los argumentos sin pantalla).
- **No ejecutado en Windows:** las pruebas nuevas (`PdfDocumentTest` usa otro proceso y `WatchService`) se verán en `windows-test` al publicar.
