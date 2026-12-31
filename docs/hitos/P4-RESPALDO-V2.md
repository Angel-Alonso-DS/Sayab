# Hito P4 — Respaldo v2

**Rama:** `hito/p4-respaldo-v2` (desde `dev`, **con P3 ya fusionado**) · **Aprobado por el usuario:** 30-dic-2026 (D-033)
**Diseño:** `docs/DISENO_C5_RESPALDO.md` (v0.2), que se copia al repositorio en este hito.
**Propósito:** implementar el diseño C5 **sin interfaz**: carpetas por sistema, formato `.sayabbak` v2 por bloques, respaldo con la app abierta o al cerrar, publicación y verificación, retención, aviso de respaldo atrasado y restauración.

## Antes de escribir código

Presentar un **plan breve** y **esperar la aprobación del usuario**. El plan debe incluir:
- las clases públicas;
- el formato exacto del archivo v2: cabecera, bloques, nonces, AAD y marca de último bloque;
- cómo se cierra y se reabre la conexión durante un respaldo con la app abierta;
- cómo se prueba que la verificación y la restauración no cargan el respaldo entero en memoria;
- cualquier choque con el diseño o con la especificación.

## Alcance

1. **Carpetas (§2 del diseño):**
   - en Windows, `%LOCALAPPDATA%\Sayab` con `datos\`, `respaldos-locales\`, `tmp\` y `logs\`;
   - en Linux, XDG;
   - `SAYAB_HOME` reemplaza la raíz;
   - `./gradlew run`, si existe, la apunta a `build/dev-data`;
   - se propone `%OneDrive%\Sayab Respaldos` como carpeta de respaldo cuando la variable existe. La carpeta elegida se guarda en `configuracion`.
2. **Formato v2 (§3):**
   - la cabecera en claro lleva la copia de `sayab.keys`;
   - la clave de respaldo se deriva con HKDF de la clave de datos y de una sal propia de cada respaldo;
   - bloques de 1 MiB con AES-256-GCM, contador en el nonce, marca de último bloque y la cabecera como AAD;
   - el contenido es el ZIP con la base, `sayab.keys`, los documentos y el manifiesto con SHA-256.
3. **Crear (§4):**
   - al cerrar, y también con la sesión abierta: se cierra la conexión, se integra el WAL, se copia y se reabre;
   - el respaldo se escribe y se verifica en `tmp\`, se publica sin sobrescribir (enlace duro o copia) y se vuelve a verificar el publicado;
   - se guardan las 2 copias en `respaldos-locales\`;
   - se registra una fila en `backups` y `crear_respaldo` en la bitácora.
4. **Cuándo (§5):** solo la lógica, con `Clock`:
   - si toca respaldar al cerrar;
   - si toca al primer bloqueo del día (no hay respaldo verificado ese día);
   - el estado «respaldo atrasado», con más de 3 días sin respaldo verificado en la carpeta elegida.
5. **Retención (§6):**
   - se conservan el más reciente de cada uno de los últimos 7 días con respaldo y el más reciente de cada uno de los últimos 12 meses naturales (D-034);
   - Sayab borra **solo** sus archivos, con el patrón de nombre (en la carpeta elegida, los que coinciden en nombre y tamaño con un respaldo registrado en `backups`, sin abrirlos; en `respaldos-locales\`, los de cabecera v2 válida de esta instalación) y **solo después** de verificar el nuevo;
   - cada borrado queda en la bitácora con una acción nueva, `eliminar_respaldo` (entidad `respaldo`). Requiere la **migración v5**, que termina con las mismas verificaciones de integridad que v4.
6. **Restaurar (§7):**
   - **en otra computadora:** con la contraseña de ese respaldo o con el código, en una carpeta de datos vacía;
   - **en la misma computadora:** `datos\` se mueve a `datos-anteriores-AAAA-MM-DD-HHMM\` y no se borra; antes se entregan la fecha del respaldo y la de los datos actuales, para el aviso de la interfaz;
   - en ambos casos se prepara en `tmp\`, se verifica, se hace un `move` atómico y se registra `restaurar_respaldo` en la base restaurada.
7. **Memoria:** verificar y restaurar procesan el respaldo por bloques, sin cargarlo entero en memoria.
8. Se elimina el formato v1: no se adopta, porque no hay datos reales.

## Fuera de alcance

Interfaz y temporizadores (solo la lógica de cuándo respaldar) · cifrado de documentos en disco (P5) · respaldos incrementales · comprobar la subida a OneDrive · dependencias nuevas.

**Límite hasta P5:** mientras los documentos no estén cifrados en disco, la preparación de la restauración en `tmp\` los contiene en claro. Se documenta en el informe y lo resuelve P5.

## Criterios de aceptación

| ID | Criterio | Método |
|---|---|---|
| P4-01 | Carpetas correctas en Windows (variables simuladas), en Linux (XDG, con y sin variables) y con `SAYAB_HOME`; `datos\`, `respaldos-locales\` y `tmp\` son hermanas bajo la raíz | T |
| P4-02 | Se detecta la alteración de la cabecera, de un bloque o de la copia de `sayab.keys`; también el truncado (falta el último bloque) y el reordenamiento o la duplicación de bloques | T |
| P4-03 | Un respaldo con la sesión abierta deja la sesión funcionando después (se puede leer y escribir), y su contenido coincide con el estado de la base | T |
| P4-04 | La publicación nunca sobrescribe. Si falla, no queda archivo con el nombre final. El archivo publicado se verifica. Quedan como máximo 2 copias locales | T |
| P4-05 | Se restaura en una carpeta nueva con la contraseña vigente al respaldar y, por separado, con el código, y después se entra. Una contraseña posterior no abre un respaldo anterior | T |
| P4-06 | Restaurar en la misma computadora mueve los datos actuales a `datos-anteriores-…`, intactos, y registra `restaurar_respaldo` | T |
| P4-07 | Retención: con un conjunto de fechas dado, se conservan exactamente los esperados. Archivos ajenos (otro nombre, cabecera inválida) no se tocan. Nada se borra si el respaldo nuevo falló. Cada borrado queda en la bitácora | T |
| P4-08 | Lógica de cuándo respaldar: al cerrar, al primer bloqueo del día y respaldo atrasado tras 3 días, con el `Clock` de la prueba | T |
| P4-09 | Verificar y restaurar no cargan el respaldo entero en memoria (prueba según el plan aprobado) | T |
| P4-10 | Migración v5 con `eliminar_respaldo`: conserva las filas y pasa las verificaciones | T |
| P4-11 | Ninguna contraseña, clave ni texto clínico de prueba en logs, excepciones o mensajes, incluidos los fallos | T |
| P4-12 | `windows-test.yml` pasa cuando el usuario hace push | P |
| P4-13 | El informe documenta el formato v2 exacto, la retención, los límites (OneDrive, documentos en claro hasta P5) y la trazabilidad | I |

## Reglas para Claude Code

- Plan primero; código solo después de la aprobación.
- Si algo del diseño no se puede cumplir o choca con la especificación, parar y preguntar.
- Copiar `DISENO_C5_RESPALDO.md` a `docs/` y actualizar «Hito en curso» en `CLAUDE.md`.
- Commits pequeños con el script firmado; sin push.
