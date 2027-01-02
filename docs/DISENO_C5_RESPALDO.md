# Diseño C5 — Respaldo en OneDrive y restauración guiada

**Versión:** 0.3 · **Fecha:** 01-ene-2027 · **Cambios:** los documentos se respaldan una sola vez, aparte de la base (D-054); formato v3; §3, §4, §6, §7 y §10. La v0.2 queda en el historial de git.
**Requisitos:** RQ-35, RQ-36, RQ-37, RNF-01, RNF-03 · **Depende de:** C4 (D-029, D-032)
**Estado:** U-C5-1 a U-C5-5 **Aprobadas** (D-033); separar los documentos **Aprobado** (D-054). Lo demás son decisiones técnicas del orquestador.

## 1. Restricciones, hechos y supuestos

| Tipo | Contenido |
|---|---|
| Dato confirmado | Ella hace sus respaldos y usa OneDrive (F2-P6). Sobre restaurar: «no lo sé, supongo que yo». |
| Dato confirmado | Hoy (P3) el respaldo es un ZIP con la base, `sayab.keys`, los documentos y un manifiesto, cifrado con la contraseña de la cuenta. Se verifica y se restaura **en memoria**, y solo con la app cerrada. |
| Restricción | Ningún respaldo sale del equipo sin cifrar (RQ-35). Los temporales no contienen datos clínicos en claro (RNF-03). La base viva no puede estar en una carpeta sincronizada (R2-06). |
| Restricción | Sin red, todo funciona: Sayab escribe en la carpeta local de OneDrive y la subida la hace el cliente de OneDrive (RNF-01). **Sayab no puede saber si OneDrive ya subió el archivo.** |
| Supuesto | La carpeta de OneDrive está en el mismo disco que `%LOCALAPPDATA%` (lo habitual). Si no, se copia en lugar de crear un enlace duro. |
| Sin verificar | Que Windows defina la variable `%OneDrive%` con la ruta de la carpeta, para proponerla por defecto. |
| Desconocido | El plan de OneDrive de la doctora (gratuito de 5 GB o Microsoft 365) y cuántos estudios y fotos adjunta (V3-4 y V3-5). |
| Dato medido | Pruebas técnicas de P7 (`docs/hitos/P7-PRUEBAS-INFORME.md`): con el formato v2, a los 5 años la carpeta ocuparía 64 GB (10 documentos por semana) o 187 GB (30), crear el respaldo tardaría ≈50 s o ≈2 min y cada cierre subiría 3.8 u 11 GB. La base sola pesa 98 MB y se respalda en 9 s. |

## 2. Ubicación de los datos

- `%LOCALAPPDATA%\Sayab\` contiene:
  - `datos\`: la base, `sayab.keys`, `sayab.keys.2`, `sayab.attempts` y `documents\`;
  - `respaldos-locales\`: los dos respaldos más recientes (U-C5-3);
  - `tmp\`: los temporales, en el mismo disco que los datos;
  - `cuarentena\`: documentos sin fila en la base; nunca se borran y no entran en los respaldos (D-035);
  - `logs\`.
- `%LOCALAPPDATA%` no lo redirige OneDrive, a diferencia de Documentos y Escritorio.
- La carpeta de respaldo la elige la doctora en el primer arranque. Se propone `%OneDrive%\Sayab Respaldos` si existe.
- **Otros sistemas (desarrollo):** en Linux se sigue XDG: los datos y los respaldos locales en `$XDG_DATA_HOME/sayab` (por defecto `~/.local/share/sayab`), los logs en `$XDG_STATE_HOME/sayab` (por defecto `~/.local/state/sayab`) y `tmp/` dentro de la carpeta de datos, para que quede en el mismo disco. Sin `%OneDrive%` no se propone ninguna carpeta de respaldo.
- **Variable `SAYAB_HOME`:** si existe, reemplaza la raíz en cualquier sistema. Es para desarrollo y pruebas (por ejemplo, `./gradlew run` la apunta a `build/dev-data`); la doctora no la ve, y RQ-31 sigue sin ofrecer la ruta como opción. Las pruebas usan carpetas temporales propias.

## 3. Formato `.sayabbak` (v3 desde D-054)

**v3:** igual que la v2, salvo que el ZIP ya **no lleva los documentos**: lleva la base, `sayab.keys`, el manifiesto y la **lista de documentos** que la base espera (id, nombre del archivo y tamaño cifrado esperado, sin excluir los retirados). La integridad de cada copia se comprueba con `DocumentFile.isIntact` contra el `hash_integridad` de la base (SHA-256 del contenido), que viaja en el propio respaldo: no hace falta otro hash ni un índice aparte. Los documentos se respaldan aparte (§4.1). Sayab escribe v3 y sigue leyendo v2.

**v2 (antecedente):**

1. **Cabecera en claro:** magic, versión 2, fecha del respaldo, versión del esquema y una **copia de `sayab.keys`**, cuyos sobres ya están cifrados.
2. **Contenido:** el ZIP actual (base cifrada, documentos, manifiesto con SHA-256), cifrado con una **clave de respaldo** derivada con HKDF de la clave de datos y de una sal propia de cada respaldo.
3. **Cifrado por bloques** de 1 MiB, con AES-256-GCM en cada bloque, contador en el nonce y marca de último bloque. La cabecera se autentica en cada bloque. Así se verifica y se restaura sin cargar todo en memoria, y un archivo truncado se detecta.
4. **Consecuencias:**
   - el respaldo automático **no pide contraseña**, porque basta la clave de datos de la sesión abierta;
   - para restaurar se usa la contraseña que había al hacer ese respaldo **o** el código de recuperación;
   - si se cambió la contraseña, los respaldos anteriores siguen abriendo con la anterior o con el código (límite de D-032).
5. Los respaldos v1 no se adoptan, porque no hay datos reales.

## 4. Crear un respaldo

1. **Copia de la base:**
   - con la app cerrándose, se cierra la conexión, se integra el WAL y se copia el archivo cifrado;
   - en un respaldo durante el uso, se guarda antes el borrador abierto y luego se cierra y se reabre la conexión. Tarda alrededor de un segundo, porque con la clave en bruto abrir la base cuesta menos de 1 ms.
2. El archivo se escribe cifrado en `tmp\` y se **verifica** ahí: se descifra completo, se compara contra el manifiesto y se abre la base.
3. **Publicación sin sobrescribir:**
   - nombre `Sayab-AAAA-MM-DD-HHMM.sayabbak`;
   - enlace duro si la carpeta está en el mismo disco; si no, copia a un archivo nuevo;
   - después se vuelve a verificar el archivo publicado;
   - el mismo archivo se guarda en `respaldos-locales\`.
4. **Registro:** una fila en `backups` (destino, cifrado, resultado de la verificación) y `crear_respaldo` en la bitácora.
5. **Si falla:** aviso claro y no queda ningún archivo con el nombre final. El respaldo local se intenta aunque falle el de OneDrive.
6. **Documento faltante (D-036):** el respaldo se publica marcado como `incompleta`, se avisa de los documentos faltantes y la retención no borra nada mientras falte alguno.

### 4.1 Documentos, una sola vez (D-054)

- **Carpeta:** `<carpeta elegida>\documentos\<id>.sayabdoc`, copia byte a byte del archivo local, que ya está cifrado y lleva su identificador autenticado (D-035). No se cifra otra vez.
- **Qué se copia:** se lista `documentos\` (nombre y tamaño; listar no descarga nada de OneDrive, H1) y se copian solo los que faltan. Los de la cuarentena no se copian.
- **Orden:** los documentos nuevos se copian **antes** de publicar el `.sayabbak`, para que todo respaldo publicado tenga sus documentos en la carpeta.
- **Publicación:** se copia a `.part`, se verifica con `isIntact` y solo entonces recibe su nombre final (enlace duro o `move` sin reemplazar): un archivo malo con el nombre final ya no podría sobrescribirse.
- **Nunca se sobrescribe ni se borra:** los documentos son inmutables y los retirados se conservan (RQ-28). Si ya existe un `<id>.sayabdoc` con otro tamaño, no se toca: el respaldo queda `incompleta` y se registra el conflicto (solo el id).
- **Verificación local:** en cada respaldo, los documentos locales se revisan por existencia y tamaño. Una vez por semana se comprueba la integridad de todos con `isIntact`, en un hilo propio que solo lee archivos y no usa la conexión a la base, así que no detiene la app ni el desbloqueo; lo dañado se marca en el siguiente respaldo (D-036). El Inicio muestra el resultado del último respaldo (D-053).
- **Carpeta nueva** (cambiarla en P8): el siguiente respaldo empieza a copiar todos los documentos, en segundo plano y por tandas, y sigue en los respaldos siguientes. Mientras falten, el respaldo queda `incompleta` y el aviso lo dice.
- **Sin espacio:** si la copia falla por falta de espacio en el disco, aviso «La carpeta de respaldo no tiene espacio.». Sayab no ve la cuota de OneDrive en la nube: eso lo avisa OneDrive (§8).
- **Copia local (U-C5-3):** `respaldos-locales\` guarda los 2 `.sayabbak` más recientes, sin documentos; los documentos locales ya están en `datos\` y copiarlos en el mismo disco no protege de nada.

## 5. Cuándo se respalda (U-C5-2)

- Al cerrar la aplicación.
- **Al primer bloqueo por inactividad del día**, si ese día no hay respaldo. La doctora suele no cerrar el programa, y un apagado de Windows puede impedir el respaldo al cerrar.
- Manual, con un botón.
- **Aviso al entrar** si pasan más de 3 días sin un respaldo verificado en la carpeta elegida (U-C5-5).

## 6. Cuántos se guardan (U-C5-1)

- **Propuesta:**
  - el más reciente de cada uno de los **últimos 7 días con respaldo** (D-034; antes, los 7 más recientes);
  - **uno por mes** durante los últimos **12 meses**.
- Sayab borra **solo sus propios archivos**. En la carpeta elegida los reconoce por nombre y tamaño registrados en la tabla `backups`, **sin abrirlos**, para no forzar descargas de OneDrive (auditoría de P4, H1). En `respaldos-locales\` los reconoce por la cabecera autenticada con la clave de datos. Lo hace solo después de verificar el respaldo nuevo, y queda en la bitácora.
- **La retención se aplica solo a los `.sayabbak`**, que ya no llevan documentos; `documentos\` no tiene retención (§4.1).
- **Con documentos faltantes o en conflicto (D-036, ajustado por D-054):** un `.sayabbak` v3 no guarda documentos, así que conservarlo no protege ninguno: la retención de los v3 sigue normal y el aviso se mantiene. Los **v2** sí pueden guardar la única copia de un documento: mientras falte alguno, no se borra ningún v2.
- **Espacio estimado a 5 años** (informe de P7): ≈1.7 GB de respaldos de la base más los documentos una vez: ≈5.6 GB con 10 documentos por semana o ≈13 GB con 30. El plan gratuito alcanzaría hacia el año 4 o el año 2 (aproximado); Microsoft 365 sobra. Se afina con V3-4 y V3-5.
- **Alternativa:** no borrar nunca, y que la doctora los gestione. Desaconsejado, porque llenaría OneDrive sin que ella lo note.

## 7. Restaurar (RQ-37)

- **En otra computadora:** el primer arranque ofrece «Empezar desde cero» o **«Restaurar un respaldo»**:
  1. se elige el archivo; se propone el más reciente de la carpeta de OneDrive;
  2. se escribe la contraseña de ese respaldo o el código de recuperación;
  3. se verifica, se restaura en `datos\` y se entra;
  4. **documentos (v3):** Sayab busca `documentos\` junto al `.sayabbak` y copia los de su lista, verificando cada uno (descifrado y SHA-256), con progreso («Copiando documentos: 120 de 2 400»). Los que falten o no verifiquen no detienen la restauración: se listan y quedan para el aviso de Inicio y la confirmación de D-037. Los archivos de la carpeta que no están en la lista se ignoran.
- **En la misma computadora** (base dañada o error grave):
  - la carpeta `datos\` actual **se mueve** a `datos-anteriores-AAAA-MM-DD-HHMM\` y **no se borra** (U-C5-4);
  - antes de confirmar se muestra la fecha del respaldo y se advierte que se pierde lo posterior.
- En la misma computadora, los documentos que ya están en `datos\` no se vuelven a copiar.
- **Preparación:** se descifra hacia `tmp\`. Lo que queda ahí sigue cifrado, porque la base y los documentos lo están (los documentos desde P5), así que no hay texto clínico en claro. Si todo verifica, se mueve con un `move` atómico dentro del mismo disco.
- **Registro:** `restaurar_respaldo` en la bitácora de la base restaurada.
- **Después de restaurar con el código:** se pide una contraseña nueva y se sugiere generar otro código.

## 8. Lo que Sayab no puede garantizar

- Que OneDrive haya subido el archivo. La guía de la doctora debe incluir revisar el ícono de OneDrive.
- La protección de respaldos guardados fuera de la carpeta elegida, por ejemplo si ella los copia a una memoria USB. Siguen cifrados, pero quedan fuera de la retención.

## 9. Decisiones del usuario

| ID | Decisión | Recomendación |
|---|---|---|
| U-C5-1 | Retención | El último de cada uno de los 7 días más recientes con respaldo (D-034) y 1 mensual durante 12 meses; Sayab borra solo sus propios respaldos antiguos |
| U-C5-2 | Momento del respaldo automático | Al cerrar y al primer bloqueo por inactividad del día |
| U-C5-3 | Copia local adicional | Sí: los 2 más recientes en `%LOCALAPPDATA%` (protege ante una base dañada, no ante la pérdida del disco) |
| U-C5-4 | Restaurar sobre datos existentes | Mover los actuales a una carpeta aparte, nunca borrarlos |
| U-C5-5 | Aviso de respaldo atrasado | Más de 3 días sin respaldo verificado |

**Para el Formulario 3 (doctora):**
- V3-4: ¿tiene OneDrive gratuito (5 GB) o Microsoft 365 (1 TB)?
- V3-5: más o menos, ¿cuántos estudios o fotos adjunta por semana?

## 10. Hito: respaldo v3 con documentos aparte (D-054)

Rama `hito/c5-documentos`: formato v3 (escribir v3, leer v2 y v3), copia única de documentos con verificación, orden documentos→respaldo, conflicto sin sobrescribir, verificación semanal de integridad, restauración con documentos y progreso, retención solo de `.sayabbak`, copia local sin documentos y el Inicio con la revisión por existencia y tamaño (D-053). Pruebas: respaldo repetido sin copiar de nuevo, documento nuevo, conflicto de tamaño, carpeta sin espacio, restauración con documentos faltantes, manipulación de una copia. Mediciones con las herramientas de `app.sayab.perf`, comparadas con el informe de P7.

## 11. Hito anterior: P4 — Respaldo v2

Formato v2 por bloques, ubicaciones en `%LOCALAPPDATA%`, respaldo con la app abierta, publicación y verificación, retención, aviso de respaldo atrasado, restauración en una carpeta nueva y sobre datos existentes, y pruebas de manipulación y truncado del archivo. Sin interfaz: las pantallas de la guía van en el hito de interfaz. Si las decisiones de U-C5 no se aprueban, se ajusta el alcance.
