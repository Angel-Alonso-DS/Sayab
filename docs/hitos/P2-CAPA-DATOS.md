# Hito P2 — Capa de datos en Java

**Rama:** `hito/p2-capa-datos` (desde `dev`) · **Aprobado por el usuario:** 24-dic-2026
**Propósito:** las operaciones clínicas de Sayab en Java sobre el esquema v3, con pruebas y **sin interfaz**. Sirve para cualquiera de los dos stacks (U-C pendiente): en JavaFX se llama directamente y en Tauri, desde el proceso Java.
**Requisitos:** los aprobados en la especificación v0.5 (RQ-01 a RQ-25, RQ-15b y RQ-43) y las decisiones D-025 a D-027.

## Antes de escribir código

Presentar un **plan breve** (paquetes, clases públicas y sus operaciones, formato del hash, manejo de transacciones y errores) y **esperar la aprobación del usuario**. Si algo exige cambiar `db/esquema_v3.sql`, se propone en el plan; no se cambia por cuenta propia.

## Alcance

1. **Pacientes (RQ-01 a RQ-06):**
   - Crear un paciente incompleto con nombre y teléfono, completar el alta, editar, archivar y desarchivar.
   - Al archivar, se elige si cancelar las citas pendientes (§5.2).
   - Al editar, se registra en la bitácora una fila por campo cambiado, sin su valor (RQ-03).
   - Aviso de posible duplicado (mismo nombre y teléfono): la operación lo informa, no lo impide (RQ-06).
2. **Búsqueda (RQ-04):**
   - Coincidencia parcial por nombre o apellidos y por teléfono, con filtro de activos o archivados y paginación.
   - Insensible a mayúsculas y a acentos (Propuesto (Claude)), por ejemplo «maria» encuentra «María». Sin columna nueva en el esquema: por ejemplo, con una función SQL registrada en la conexión.
3. **Citas (RQ-20 a RQ-25):**
   - Agendar con un paciente existente o con uno nuevo mínimo, en una sola transacción.
   - Reprogramar, cancelar y marcar «no se presentó».
   - Consultar las citas de un día y de una semana, y las de hoy.
   - Un traslape se informa como una excepción propia de «horario ocupado».
4. **Notas (RQ-08 a RQ-12, RQ-43):**
   - El tipo se asigna solo: `primera` si el paciente no tiene una vigente; `subsecuente` si ya la tiene.
   - **Iniciar una nota desde una cita la marca como Realizada en la misma transacción** (RQ-24).
   - Guardar el borrador; cerrar con la copia del firmante y el hash; descartar; anular con motivo.
   - Lista de «notas por cerrar» (RQ-11).
5. **Hash de cierre (RQ-10):** formato canónico y **versionado**, por ejemplo `v1:` seguido del SHA-256 en hexadecimal. Cubre:
   - los identificadores de la nota, el paciente y la cita, y el tipo;
   - todos los apartados;
   - los signos vitales;
   - la fecha de cierre y el nombre y la cédula del firmante;
   - los documentos ligados (id y `hash_integridad`).
   
   La serialización no debe ser ambigua (por ejemplo, campos con prefijo de longitud o JSON canónico). Se calcula sobre los valores tal como se guardan, sin normalizar el texto. La verificación recalcula el hash y lo compara.
6. **Aclaratorias (RQ-13):** crear sobre una nota cerrada, guardar, cerrar con firma y hash (mismo método), y descartar.
7. **Antecedentes (RQ-15 a RQ-19):**
   - Agregar, reemplazar y retirar antecedentes, alergias y tamizajes.
   - Guardar una nueva versión de los datos gineco-obstétricos.
   - Leer lo vigente (vistas `*_vigentes`) y el historial completo.
8. **Signos vitales e IMC (RQ-14):** guardar los signos de un borrador. El IMC se calcula (peso en kg / talla en m², con un decimal) y no existe sin peso o sin talla.
9. **Perfil y configuración:** crear y editar el perfil (nombre y cédula) y leer y cambiar la duración de la cita.
   - El perfil se crea **antes** de cualquier registro en la bitácora, lo que resuelve H4 para P2.
   - Los registros de `acceso` y `acceso_fallido` quedan para C4.
10. **Bitácora:** toda operación de la lista de `registro_actividad` escribe su registro **en la misma transacción**.
11. **Errores:** excepciones de dominio con mensajes fijos en español, aptos para mostrarse en pantalla. Los mensajes de los triggers se traducen a esas excepciones, y ninguna lleva datos clínicos.
12. **Tiempo:** un `Clock` inyectable para las pruebas. Los registros se guardan en UTC con el formato `YYYY-MM-DD HH:MM:SS`; las citas, en hora local.

## Fuera de alcance

Interfaz · contraseña, acceso y recuperación (C4) · documentos en disco: guardar archivos, calcular su hash y visor (hito propio) · cambios al respaldo (C5) · exportación (U-E) · captura de expedientes previos (RQ-39) · datos de Inicio (RQ-29) · dependencias nuevas (JDBC directo; si alguna hace falta, se pide).

## Criterios de aceptación

| ID | Criterio | Método |
|---|---|---|
| P2-01 | Pacientes: crear incompleto, completar, editar (una fila de bitácora por campo, sin valores), archivar con o sin cancelar las citas pendientes, desarchivar, aviso de duplicado | T |
| P2-02 | Búsqueda parcial, sin distinguir mayúsculas ni acentos, por nombre, apellido y teléfono; filtro de activos o archivados; paginación estable | T |
| P2-03 | Citas: agendar (también con paciente nuevo, de forma atómica), reprogramar, cancelar, «no se presentó», consultas por día, semana y hoy; el traslape llega como «horario ocupado» | T |
| P2-04 | Notas: tipo automático; iniciar desde una cita la deja Realizada en la misma transacción (si algo falla, ni nota ni cambio de cita); borrador, cierre, descarte, anulación y notas por cerrar | T |
| P2-05 | Hash: un vector fijo (entrada conocida → hash conocido) congela el formato `v1`; alterar cualquier campo cubierto (apartado, signo, firmante, fecha de cierre o documento ligado) hace fallar la verificación; reabrir la base no cambia el resultado | T |
| P2-06 | Aclaratorias: crear, cerrar con hash, descartar, y las reglas de D-025 vistas desde Java | T |
| P2-07 | Antecedentes, alergias, tamizajes y gineco-obstétricos: agregar, reemplazar, retirar y leer lo vigente y el historial | T |
| P2-08 | IMC correcto, con talla en cm; sin peso o sin talla no hay IMC | T |
| P2-09 | Atomicidad: si falla el registro de la bitácora, la operación se revierte, y viceversa (con un fallo provocado en la prueba) | T |
| P2-10 | Ningún texto clínico de prueba aparece en excepciones, mensajes ni logs al ejecutar todas las operaciones, incluidas las que fallan | T |
| P2-11 | `windows-test.yml` pasa cuando el usuario hace push | P |
| P2-12 | El informe tiene una tabla de trazabilidad RQ → operación → prueba | I |

## Reglas para Claude Code

- Plan primero; código solo después de la aprobación.
- Si una regla clínica no se puede garantizar o choca con la especificación, parar y preguntar.
- Actualizar en `CLAUDE.md` la línea «Hito en curso».
- Commits pequeños mediante el script de commits firmados; sin push.

## Informe de cierre

`docs/hitos/P2-INFORME.md`: estado de cada criterio con su evidencia, trazabilidad (P2-12), formato exacto del hash `v1`, decisiones técnicas tomadas, supuestos y lo que queda para el hito siguiente.
