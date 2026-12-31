# Hito P5 — Documentos cifrados en disco

**Rama:** `hito/p5-documentos` (desde `dev`, con P4 fusionado) · **Aprobado por el usuario:** 30-dic-2026
**Requisitos y decisiones:**
- RQ-26: adjuntar PDF, JPG y PNG al expediente o a una nota;
- RQ-27: verlos dentro del programa;
- RQ-28: retirarlos con motivo;
- RNF-02, RNF-03 y RNF-08;
- U-C4-5 / D-029: documentos cifrados;
- D-025 y D-026: enlace solo a borradores; se puede retirar un documento de una nota cerrada;
- diseño C4 §3.5.

**Propósito:** guardar, leer y retirar documentos cifrados **sin interfaz** (el visor llega con la interfaz). Con esto se elimina el límite de P4: los documentos en claro en `tmp\` al restaurar.

## Antes de escribir código

Presentar un **plan breve** y **esperar la aprobación del usuario**. Debe incluir:
- las clases públicas;
- el formato exacto del archivo cifrado;
- qué se reutiliza del formato por bloques de P4;
- el orden entre el archivo y la fila de la base al adjuntar;
- el tratamiento de los archivos huérfanos;
- cualquier choque con la especificación o con el diseño.

## Alcance

1. **Adjuntar:**
   - desde la ruta de un archivo elegido, al expediente o, si está en borrador, a una nota o aclaratoria;
   - el tipo se acepta por su **contenido** (firma de PDF, JPG o PNG), no por la extensión, y se guarda su `mime_type`;
   - límite de tamaño de **50 MB** por archivo (Propuesto (Claude), revisable con la respuesta V3-5);
   - se registra `adjuntar_documento`.
2. **Almacenamiento:**
   - cada documento se guarda en `datos\documents\` con un nombre **aleatorio**, sin el nombre original, el paciente ni la fecha;
   - el nombre original solo se guarda en la base (cifrada);
   - `ruta_archivo` es relativa a `documents\`.
3. **Cifrado:**
   - con la clave de documentos de la sesión y una clave por archivo derivada con HKDF a partir de una sal propia;
   - por bloques con AES-256-GCM, como el respaldo v2;
   - la cabecera y un identificador propio del documento se autentican, de modo que **intercambiar dos archivos se detecta**.
4. **Hash:**
   - `hash_integridad` = SHA-256 del contenido **original**, calculado mientras se cifra, con un formato fijo que se documenta;
   - es el valor que ya incluye el hash de cierre de las notas (P2).
5. **Leer:**
   - el documento se descifra **en memoria** y se entrega completo solo si todos los bloques autentican y el hash coincide;
   - si algo falla, no se entrega contenido parcial;
   - nunca se escribe en claro en el disco, ni siquiera en `tmp\`.
6. **Retirar:** con motivo, mediante el trigger existente; el archivo se conserva y se registra `retirar_documento`.
7. **Atomicidad y huérfanos:**
   - si falla la fila de la base, no queda el archivo en `documents\`;
   - si el proceso se corta, el archivo que haya quedado sin fila se **mueve a una carpeta de cuarentena** al arrancar, **nunca se borra**, y se anota en el log sin datos clínicos.
8. **Respaldo:** los documentos ya cifrados entran tal cual en el respaldo v2, y la preparación de una restauración ya no contiene nada en claro. Se actualiza el límite en `docs/hitos/P4-INFORME.md`.

## Fuera de alcance

Visor y selección de archivo (interfaz) · exportar o imprimir (U-E) · otros formatos (HEIC, DOCX) · recortar o comprimir imágenes · migrar documentos en claro (no hay datos reales) · dependencias nuevas.

## Criterios de aceptación

| ID | Criterio | Método |
|---|---|---|
| P5-01 | Se aceptan PDF, JPG y PNG reconocidos por su contenido; se rechazan otros tipos, un PDF renombrado como `.png` se identifica como PDF y un archivo de más de 50 MB se rechaza | T |
| P5-02 | En disco no aparece ningún fragmento del contenido original (se busca un marcador conocido) ni el nombre original en la ruta | T |
| P5-03 | Leer devuelve exactamente los bytes originales. Alterar un byte, truncar, añadir o intercambiar los archivos de dos documentos produce un error, sin contenido parcial | T |
| P5-04 | `hash_integridad` coincide con el SHA-256 del original. Una nota cerrada con un documento ligado se verifica bien, y alterar el `hash_integridad` en la base hace fallar su verificación | T |
| P5-05 | Solo se liga a un borrador del mismo paciente. Un documento de una nota cerrada se retira con motivo y su archivo se conserva. Quedan los dos registros en la bitácora | T |
| P5-06 | Si la fila falla, no queda archivo. Un archivo sin fila (simulando un corte) se mueve a cuarentena al arrancar, sin borrarse | T |
| P5-07 | Ni al adjuntar ni al leer se escribe contenido en claro en `datos\`, `tmp\` ni `respaldos-locales\` (búsqueda del marcador después de cada operación) | T |
| P5-08 | Un respaldo con documentos se restaura en otra carpeta y los documentos se leen bien; durante la preparación, `tmp\` no contiene el marcador | T |
| P5-09 | Ningún nombre original, contenido, clave ni texto clínico de prueba aparece en logs, excepciones o mensajes | T |
| P5-10 | `windows-test.yml` pasa cuando el usuario hace push | P |
| P5-11 | El informe documenta el formato exacto, el límite de tamaño, la cuarentena y la trazabilidad | I |

## Reglas para Claude Code

- Plan primero; código solo después de la aprobación.
- Si algo choca con la especificación o con el diseño, parar y preguntar.
- Actualizar «Hito en curso» en `CLAUDE.md`.
- Commits pequeños con el script firmado; sin push.
