# Diseño C5 — Respaldo en OneDrive y restauración guiada

**Versión:** 0.2 · **Fecha:** 30-dic-2026 · **Cambios:** U-C5-1 a U-C5-5 aprobadas (D-033); §2 añade las carpetas en Linux y la variable para desarrollo.
**Requisitos:** RQ-35, RQ-36, RQ-37, RNF-01, RNF-03 · **Depende de:** C4 (D-029, D-032)
**Estado:** U-C5-1 a U-C5-5 **Aprobadas** (D-033). Lo demás son decisiones técnicas del orquestador.

## 1. Restricciones, hechos y supuestos

| Tipo | Contenido |
|---|---|
| Dato confirmado | Ella hace sus respaldos y usa OneDrive (F2-P6). Sobre restaurar: «no lo sé, supongo que yo». |
| Dato confirmado | Hoy (P3) el respaldo es un ZIP con la base, `sayab.keys`, los documentos y un manifiesto, cifrado con la contraseña de la cuenta. Se verifica y se restaura **en memoria**, y solo con la app cerrada. |
| Restricción | Ningún respaldo sale del equipo sin cifrar (RQ-35). Los temporales no contienen datos clínicos en claro (RNF-03). La base viva no puede estar en una carpeta sincronizada (R2-06). |
| Restricción | Sin red, todo funciona: Sayab escribe en la carpeta local de OneDrive y la subida la hace el cliente de OneDrive (RNF-01). **Sayab no puede saber si OneDrive ya subió el archivo.** |
| Supuesto | La carpeta de OneDrive está en el mismo disco que `%LOCALAPPDATA%` (lo habitual). Si no, se copia en lugar de crear un enlace duro. |
| Sin verificar | Que Windows defina la variable `%OneDrive%` con la ruta de la carpeta, para proponerla por defecto. |
| Desconocido | El plan de OneDrive de la doctora (gratuito de 5 GB o Microsoft 365) y cuántos estudios y fotos adjunta. Ambos deciden el espacio que ocupan los respaldos. |

## 2. Ubicación de los datos

- `%LOCALAPPDATA%\Sayab\` contiene:
  - `datos\`: la base, `sayab.keys`, `sayab.keys.2`, `sayab.attempts` y `documents\`;
  - `respaldos-locales\`: los dos respaldos más recientes (U-C5-3);
  - `tmp\`: los temporales, en el mismo disco que los datos;
  - `cuarentena\`: los archivos de `documents\` que quedaron sin fila en la base (D-035). Es hermana de `datos\`: sobrevive a una restauración y no entra en los respaldos;
  - `logs\`.
- `%LOCALAPPDATA%` no lo redirige OneDrive, a diferencia de Documentos y Escritorio.
- La carpeta de respaldo la elige la doctora en el primer arranque. Se propone `%OneDrive%\Sayab Respaldos` si existe.
- **Otros sistemas (desarrollo):** en Linux se sigue XDG: los datos y los respaldos locales en `$XDG_DATA_HOME/sayab` (por defecto `~/.local/share/sayab`), los logs en `$XDG_STATE_HOME/sayab` (por defecto `~/.local/state/sayab`) y `tmp/` dentro de la carpeta de datos, para que quede en el mismo disco. Sin `%OneDrive%` no se propone ninguna carpeta de respaldo.
- **Variable `SAYAB_HOME`:** si existe, reemplaza la raíz en cualquier sistema. Es para desarrollo y pruebas (por ejemplo, `./gradlew run` la apunta a `build/dev-data`); la doctora no la ve, y RQ-31 sigue sin ofrecer la ruta como opción. Las pruebas usan carpetas temporales propias.

## 3. Formato `.sayabbak` v2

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
   - **Documentos faltantes o dañados (D-036, D-037):** cada documento se autentica por bloques y se compara su hash, en streaming. Si el archivo de alguno falta o está dañado, el respaldo se publica igual, con `verificacion = 'incompleta'`, y cuenta como verificado para los avisos (§5). La aplicación informa cuántos son y el log solo anota la cantidad. Mientras haya alguno, la retención (§6) no borra ningún respaldo, ni en la carpeta elegida ni en `respaldos-locales\`, porque uno anterior puede tener la única copia.
5. **Si falla:** aviso claro y no queda ningún archivo con el nombre final. El respaldo local se intenta aunque falle el de OneDrive.

## 5. Cuándo se respalda (U-C5-2)

- Al cerrar la aplicación.
- **Al primer bloqueo por inactividad del día**, si ese día no hay respaldo. La doctora suele no cerrar el programa, y un apagado de Windows puede impedir el respaldo al cerrar.
- Manual, con un botón.
- **Aviso al entrar** si pasan más de 3 días sin un respaldo verificado en la carpeta elegida (U-C5-5).

## 6. Cuántos se guardan (U-C5-1)

- **Regla (D-034):**
  - el más reciente de cada uno de los **últimos 7 días con respaldo**;
  - más el más reciente de cada uno de los **últimos 12 meses naturales**.
- Sayab borra **solo sus propios archivos**, con el patrón de nombre:
  - **en la carpeta elegida**, los que coinciden en **nombre y tamaño** con un respaldo registrado en `backups`, **sin abrirlos**, para no descargar los que OneDrive tiene solo en la nube;
  - **en `respaldos-locales\`**, los que tienen una **cabecera** válida de esta instalación.
  Lo hace solo después de verificar el respaldo nuevo, y queda en la bitácora.
- **Espacio:** cada respaldo es completo e incluye todos los documentos. Con unos 20 respaldos, 500 MB de documentos ocuparían unos 10 GB y no cabrían en el plan gratuito de OneDrive. Sayab avisa cuando un respaldo supera un umbral. Los respaldos incrementales quedan después del MVP.
- **Alternativa:** no borrar nunca, y que la doctora los gestione. Desaconsejado, porque llenaría OneDrive sin que ella lo note.

## 7. Restaurar (RQ-37)

- **En otra computadora:** el primer arranque ofrece «Empezar desde cero» o **«Restaurar un respaldo»**:
  1. se elige el archivo; se propone el más reciente de la carpeta de OneDrive;
  2. se escribe la contraseña de ese respaldo o el código de recuperación;
  3. se verifica, se restaura en `datos\` y se entra.
- **En la misma computadora** (base dañada o error grave):
  - la carpeta `datos\` actual **se mueve** a `datos-anteriores-AAAA-MM-DD-HHMM\` y **no se borra** (U-C5-4);
  - antes de confirmar se muestra la fecha del respaldo y se advierte que se pierde lo posterior.
- **Preparación:** se descifra hacia `tmp\`. Lo que queda ahí sigue cifrado, porque la base y los documentos lo están (los documentos desde P5), así que no hay texto clínico en claro. Si todo verifica, se mueve con un `move` atómico dentro del mismo disco.
- **Registro:** `restaurar_respaldo` en la bitácora de la base restaurada.
- **Después de restaurar con el código:** se pide una contraseña nueva y se sugiere generar otro código.

## 8. Lo que Sayab no puede garantizar

- Que OneDrive haya subido el archivo. La guía de la doctora debe incluir revisar el ícono de OneDrive.
- La protección de respaldos guardados fuera de la carpeta elegida, por ejemplo si ella los copia a una memoria USB. Siguen cifrados, pero quedan fuera de la retención.

## 9. Decisiones del usuario

| ID | Decisión | Recomendación |
|---|---|---|
| U-C5-1 | Retención | El más reciente de cada uno de los últimos 7 días con respaldo y de los últimos 12 meses naturales (D-034); Sayab borra solo sus propios respaldos antiguos |
| U-C5-2 | Momento del respaldo automático | Al cerrar y al primer bloqueo por inactividad del día |
| U-C5-3 | Copia local adicional | Sí: los 2 más recientes en `%LOCALAPPDATA%` (protege ante una base dañada, no ante la pérdida del disco) |
| U-C5-4 | Restaurar sobre datos existentes | Mover los actuales a una carpeta aparte, nunca borrarlos |
| U-C5-5 | Aviso de respaldo atrasado | Más de 3 días sin respaldo verificado |

**Para el Formulario 3 (doctora):**
- V3-4: ¿tiene OneDrive gratuito (5 GB) o Microsoft 365 (1 TB)?
- V3-5: más o menos, ¿cuántos estudios o fotos adjunta por semana?

## 10. Hito propuesto: P4 — Respaldo v2

Formato v2 por bloques, ubicaciones en `%LOCALAPPDATA%`, respaldo con la app abierta, publicación y verificación, retención, aviso de respaldo atrasado, restauración en una carpeta nueva y sobre datos existentes, y pruebas de manipulación y truncado del archivo. Sin interfaz: las pantallas de la guía van en el hito de interfaz. Si las decisiones de U-C5 no se aprueban, se ajusta el alcance.
