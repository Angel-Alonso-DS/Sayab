# Diseño del hito P7A: expediente clínico (parte A)

**Versión:** 0.2 · **Fecha:** 01-ene-2027 · **Estado:** Propuesto; U-P7A-1 aprobada (D-052).
**Base:** especificación v0.5 (RQ-03, RQ-07 a RQ-19, RQ-24, RQ-26 a RQ-28, RQ-43), `DISENO_INTERFAZ.md` v0.2, `DISENO_VISUAL.md` v0.2, D-025, D-026, D-028, D-035 a D-037, D-043, D-046 a D-048, D-050; esquema v6; capas `clinic` y `documents` de P2 y P5; maquetas del Formulario 3 (`pdf/maquetas_p7/`).

## 1. Restricciones, hechos y supuestos

| Tipo | Contenido |
|---|---|
| Dato confirmado | La capa de datos de notas ya existe y está probada: `Notes` (`start`, `startFromAppointment`, `saveDraft`, `saveVitals`, `close`, `discard`, `annul`, `verify`, aclaraciones y `pendingToClose`), `NoteHash` v1, `History` (antecedentes, alergias, tamizajes y gineco-obstétricos con historial), `Patients.update` con bitácora por campo, y `Documents` (adjuntar, leer, retirar, cuarentena). |
| Dato confirmado | Los disparadores del esquema v6 ya imponen las reglas: solo se edita un borrador; una nota cerrada solo se anula, una vez; no se cierra una nota vacía ni la de un paciente con datos incompletos; la firma debe coincidir con el perfil; una sola primera nota vigente por paciente y una nota vigente por cita; nada se borra. |
| Dato confirmado | La huella de cierre incluye los documentos ligados (id y SHA-256). Retirar después un documento no altera la huella (D-026). |
| Restricción | Nada de la base ni del disco en el hilo de JavaFX. Ningún dato clínico en logs, errores ni temporales. Con la pantalla bloqueada no se ve nada del expediente. |
| Restricción | Dependencia nueva solo PDFBox (D-050), configurada según el informe de las pruebas técnicas. |
| Desconocido | V3-2 (parentesco obligatorio), V3-8 (campos de la ficha), V3-9 (CIE-10) y la opinión de la doctora sobre las pestañas de la nota. Van a P7B. |
| Supuesto | Las pruebas técnicas confirman que PDFBox dibuja un PDF de 50 MB desde memoria sin temporales y con memoria razonable. Si no, el visor se replantea antes de la subetapa b. |

## 2. Alcance

**P7A (este documento):** el expediente con sus cuatro pestañas, la captura y la lectura de notas, las aclaraciones y la anulación, la historia clínica, los documentos con su visor y la migración v7, «Iniciar consulta» desde una cita, completar el alta y editar al paciente.

**P7B (después del Formulario 3):** los ajustes de la captura según la doctora (pestañas o una sola página), los campos nuevos de la ficha (V3-8), el diagnóstico con CIE-10 si entra (V3-9) y el parentesco opcional si hace falta (V3-2). La vista de captura de P7A se construye con pestañas sobre un modelo independiente de la vista, así que un cambio de P7B toca solo la vista.

**Fuera de P7:** la captura de información histórica (RQ-39), exportar a PDF (RQ-38, pendiente de U-E) y todo P8.

## 3. Expediente (P-08)

- **Entrada:** fila de Pacientes, «Últimos pacientes» de Inicio, el detalle de una cita («Ver expediente») y «Notas por cerrar».
- **Cabecera:** nombre, edad, sexo y teléfono; botones «+ Agendar cita» y «+ Nueva nota».
- **Pestañas (RQ-07):** Resumen, Historia clínica, Notas y Documentos. Ctrl+Tab y Ctrl+Mayús+Tab cambian de pestaña.
- **Paciente archivado:** franja «Paciente archivado» con «Desarchivar». Se puede leer todo y agregar aclaraciones (D-028); no se crean notas ni citas.
- **Paciente con datos incompletos:** franja «Datos incompletos» con «Completar datos». Se puede escribir un borrador, pero no cerrarlo (disparador de cierre).
- **Resumen** (maqueta 2):
  - alergias vigentes con su severidad y enfermedades crónicas vigentes, en un recuadro de aviso;
  - últimos signos vitales, tomados de la última nota **cerrada** y no anulada, con su fecha;
  - próxima cita pendiente, con «Iniciar consulta» y «Reprogramar»;
  - notas abiertas (borradores y aclaraciones en borrador) con los apartados que les faltan y «Retomar»;
  - datos del paciente (fecha de nacimiento, tipo de sangre, CURP, correo, dirección) con «Editar datos».
- La pantalla actual de ficha (`PatientRecordModel`) se sustituye por el expediente.

## 4. Notas

### 4.1 Estados y acciones

| Estado | Se ve en | Acciones |
|---|---|---|
| Borrador | Editor (P-14) | Editar (se guarda solo), cerrar, descartar |
| Cerrada | Lectura (P-15) | Agregar aclaración, anular |
| Anulada | Lectura, tachada, con su motivo | Ninguna |
| Descartada | Solo con «Ver descartadas» en la lista | Ninguna; conserva su contenido (D-025) |

### 4.2 Crear

- «+ Nueva nota» llama a `Notes.start`. Si el paciente ya tiene un borrador, pregunta primero: «Tiene una nota abierta del 18/NOV/2026. ¿Retomarla o empezar otra?».
- «Iniciar consulta» llama a `startFromAppointment`, que marca la cita como realizada. Si el paciente tiene datos incompletos, antes se abre «Completar datos» (F-07); si lo cancela, no se crea la nota.
- La primera nota del paciente la decide la capa (`tipo`) y el editor muestra entonces «Padecimiento actual» e «Interrogatorio por aparatos y sistemas» (este último opcional, RQ-43).
- Cada nota abre un solo editor. Si ya está abierta, la navegación lleva a ese editor.

### 4.3 Editor (P-14, maqueta 1)

- **Pestañas:**
  - Anamnesis: motivo, padecimiento actual, interrogatorio y evolución;
  - Exploración: signos vitales y exploración física;
  - Estudios: resultados y documentos ligados;
  - Diagnóstico;
  - Plan: tratamiento e indicaciones, plan, y pronóstico plegado si está vacío (RQ-09).
- Un punto en la pestaña indica que tiene texto. Los apartados de texto son áreas que crecen con el contenido; sin límite de longitud.
- **Guardado automático:**
  - 2 s después de la última tecla, al cambiar de pestaña, al salir del editor, al bloquearse la pantalla y al cerrar la app (`DISENO_INTERFAZ.md` §3.6);
  - se guarda en el hilo de trabajo con `saveDraft` y `saveVitals`;
  - la cabecera dice «Guardando…», «Guardado a las 10:24» o «No se pudo guardar; se reintentará», y lo escrito se conserva en memoria hasta que se guarde;
  - en un cierre inesperado se pierden como mucho los últimos 2 s; no se escribe nada fuera de la base.
- **Signos vitales:**
  - formatos: presión `120/80`; frecuencias y saturación en enteros; temperatura, peso y talla con un decimal, aceptando coma o punto;
  - un valor mal escrito se marca bajo su campo («Escriba la presión como 120/80.») y no se guarda hasta corregirlo; el resto de la nota sí se guarda;
  - dos niveles (U-P7A-1, D-052): fuera del rango de aviso, «Revise el valor: está fuera de lo habitual.», sin bloquear; fuera del límite, el valor no se guarda y el mensaje dice cómo corregirlo:

    | Signo | Aviso fuera de | No se guarda si |
    |---|---|---|
    | Frecuencia cardiaca | 25–250 lpm | ≤ 0 o > 350 |
    | Frecuencia respiratoria | 6–80 rpm | ≤ 0 o > 150 |
    | Temperatura | 32–43 °C | < 20 o > 46; entre 90 y 110: «Parece °F; escriba la temperatura en °C.» |
    | Saturación de oxígeno | 65–100 % | < 0 o > 100 |
    | Presión sistólica | 45–260 mmHg | > 350 |
    | Presión diastólica | 20–150 mmHg | > 250, o mayor o igual que la sistólica: «La sistólica debe ser mayor que la diastólica.» |
    | Peso | 0.4–350 kg | ≤ 0 o > 700 |
    | Talla | 25–250 cm | > 280; menor que 3: «Escriba la talla en centímetros (172).» |

    Los rangos viven en una sola clase pura con pruebas de cada borde;
  - el IMC se calcula con `Vitals.bmi()` y se muestra sin clasificación (D-048).
- **Cerrar nota:**
  - primero guarda;
  - luego confirma: «¿Cerrar la nota?», con «Quedan vacíos: Diagnóstico, Plan.» si aplica y «Después no se puede cambiar.», y los botones [Volver] [Cerrar la nota];
  - errores de la capa: «Complete los datos del paciente para cerrar la nota.» (con «Completar datos») y «La nota está vacía.».
- **Descartar borrador:** «¿Descartar el borrador? Se conserva, pero ya no se puede retomar.», con [Volver] [Descartar borrador].
- **Salir:** vuelve al expediente; el borrador queda guardado y aparece en «Notas por cerrar».

### 4.4 Lectura (P-15, maqueta 3)

- Cabecera con creación, cierre, quién la elaboró y su cédula (RQ-12).
- Solo aparecen los apartados con texto. Los signos van con unidades y el IMC.
- Los documentos ligados se muestran con «Ver».
- Al abrirla se llama a `verify`. Si falla, aparece la franja «El contenido de esta nota no coincide con el que se cerró. No la modifique y avise a quien le instaló Sayab.», y se registra en el log solo el código del error y el id.
- **Aclaraciones (RQ-13):**
  - van debajo de la nota, en orden, cada una con su fecha y su estado;
  - «+ Agregar nota aclaratoria» abre un editor en línea con guardado automático, adjuntar documento, «Descartar» y «Cerrar aclaración»; el cierre confirma como la nota.
- **Anular:** pide el motivo (obligatorio) y confirma «¿Anular la nota? Quedará tachada y visible con su motivo.». Un borrador de aclaración de una nota anulada solo se puede descartar.

### 4.5 Lista (P-09)

- Más recientes primero, con fecha y hora, la primera línea del motivo y del diagnóstico, y el estado como etiqueta. Se abre con clic o con Intro.
- «Ver descartadas» muestra también las descartadas. La lista trae solo lo que muestra, no el contenido completo.
- La tarjeta «Notas por cerrar» de Inicio abre la lista de `pendingToClose` con el paciente y la fecha de cada una.
- «Última consulta» (Inicio y Pacientes) pasa a mostrar la fecha de la última nota cerrada y no anulada.

## 5. Historia clínica (P-10 y P-12)

- **Subsecciones:**
  - heredofamiliares;
  - personales patológicos (alergias y crónicas, quirúrgicos, hospitalizaciones, traumatismos, transfusiones, otros);
  - no patológicos (RQ-15b);
  - gineco-obstétricos;
  - Papanicolaou y mastografía.

  La sección gineco-obstétrica se muestra para cualquier sexo; ningún campo es obligatorio (RQ-17).
- Cada subsección muestra lo vigente y «+ Agregar». Cada elemento tiene:
  - «Corregir», que crea un reemplazo (`Register.replace`);
  - «Retirar», que pide un motivo (`withdraw`);
  - «Ver cambios», con todas las versiones y sus fechas (RQ-19).
- **Formularios:**
  - alergia: sustancia, reacción y severidad (leve, moderada, grave, desconocida) con botones de opción;
  - heredofamiliar: parentesco (hoy obligatorio, V3-2) y descripción;
  - patológico y no patológico: tipo, descripción y fecha opcional;
  - tamizaje: tipo, fecha y resultado; uno nuevo nunca sustituye a los anteriores (RQ-18);
  - gineco-obstétrico: el formulario completo; guardar crea una versión nueva, con «Ver anteriores».
- La historia clínica no se cierra: es un registro vivo con historial (RQ-08).

## 6. Documentos (P-11, P-13 y visor)

### 6.1 Migración v7 (D-048)

- `ALTER TABLE documentos ADD COLUMN descripcion TEXT CHECK (descripcion IS NULL OR length(descripcion) BETWEEN 1 AND 120)`.
- Se vuelve a crear `trg_documentos_update` con `new.descripcion IS old.descripcion`: la descripción se escribe al adjuntar y no cambia.
- La huella de cierre no cambia (solo usa el id y el SHA-256 del documento).
- Se ejecuta en la misma transacción, termina con `foreign_key_check` e `integrity_check`, y aplica también al abrir un respaldo restaurado de la v6.

### 6.2 Lista y adjuntar

- **Columnas:** descripción (o el nombre del archivo, si no tiene), tipo, fecha, nota vinculada («Nota del 18/NOV/2026») y las acciones «Ver» y «Retirar».
- **Filtro:** empieza en «Activos»; con «Ver retirados» aparecen tachados, con su motivo (RQ-28).
- **Adjuntar:**
  - selector con filtro PDF, JPG y PNG que abre en Descargas o en la última carpeta de la sesión;
  - descripción opcional de hasta 120 caracteres;
  - desde el editor (pestaña Estudios o aclaración) se liga al borrador; desde el expediente, solo al paciente;
  - se muestran los mensajes que ya da `DocumentException` (por ejemplo, «El archivo pasa del límite de 50 MB.»).
- **Retirar:** pide el motivo y confirma «¿Retirar el documento? Se conserva, pero deja de mostrarse.».

### 6.3 Visor

- Se abre dentro de la app, ocupando el contenido, con «Cerrar» y Esc.
- **PDF:**
  - se dibuja con PDFBox desde los bytes que devuelve `Documents.read`, con la configuración que dejen las pruebas técnicas (solo memoria, sin temporales);
  - la página actual se dibuja con su zoom, la siguiente se prepara y se guardan como mucho 3 páginas;
  - controles: página anterior y siguiente, «3 de 12», zoom de 50 % a 300 % y «Ajustar al ancho»; teclas RePág, AvPág, + y −.
- **Imagen:** `ImageView` girada según la orientación EXIF (lector propio de las pruebas técnicas), con zoom y «Girar» (solo en la vista, no se guarda).
- **Memoria:**
  - al cerrar el visor se sueltan las referencias y se ponen a cero los arreglos de bytes que sea posible;
  - al bloquearse la pantalla, el visor se cierra;
  - nada se escribe a disco.
- **Errores:** «No se pudo abrir el documento: falta o está dañado.», que lleva a los avisos de D-036 y D-037 de Inicio.

## 7. Citas, alta e Inicio

- El detalle de una cita suma «Iniciar consulta» (pendiente o realizada sin nota), «Ver nota» (si tiene una vigente) y «Ver expediente».
- **Completar datos (F-07)** reutiliza el formulario de alta en modo completar; al guardar, el flujo sigue a la nota.
- **Editar paciente (P-07)** reutiliza el formulario en modo editar, con `Patients.update`, que ya registra cada campo cambiado en la bitácora (RQ-03). Se aplican las reglas de D-046 y D-047: fecha escrita, sexo con botones de opción y errores bajo el campo.

## 8. Pruebas

- **Modelos:**
  - guardado automático con reloj falso: espera de 2 s, cambio de pestaña, salir, bloqueo y fallo de guardado con reintento;
  - flujo de cierre con apartados vacíos;
  - validación y avisos de los signos vitales, e IMC;
  - primera nota;
  - flujo de «Iniciar consulta» con un paciente incompleto;
  - borrador existente al crear;
  - anulación y aclaraciones;
  - expediente de un paciente archivado, de solo lectura.
- **Migración v7:**
  - filas previas sin descripción;
  - la descripción es inmutable;
  - longitud de la descripción;
  - restaurar un respaldo v6.
- **Visor:**
  - ningún archivo nuevo en el directorio temporal;
  - caché de como mucho 3 páginas;
  - se cierra al bloquearse;
  - las cuatro orientaciones EXIF;
  - un PDF dañado muestra el mensaje y el log no trae rutas ni contenido.
- **Logs:** capturar el log durante todos los flujos y comprobar que no contiene texto clínico (motivos, diagnósticos, descripciones, nombres).
- **Interfaz:**
  - orden de tabulación del editor y del expediente;
  - Ctrl+Tab entre pestañas;
  - foco que vuelve al cerrar los diálogos (D-047);
  - capturas a 1366×689 y 1280×641.

## 9. Subetapas propuestas para Claude Code

| Subetapa | Contenido | Depende de |
|---|---|---|
| a | Migración v7; lista, adjuntar y retirar documentos | — |
| b | Visor de PDF e imágenes | a; informe de las pruebas técnicas |
| c | Estructura del expediente, Resumen y editar paciente | — |
| d | Historia clínica | c |
| e | Editor de notas: modelo, guardado automático, signos vitales, cerrar, descartar | c |
| f | Lectura de notas, aclaraciones, anulación y lista | e |
| g | Iniciar consulta, completar datos, «Notas por cerrar» y «Última consulta» | e, f |

Cada subetapa deja pruebas en verde y capturas. La prueba manual en Windows se hace al final, con la lista del informe.

## 10. Decisiones

| ID | Decisión | Propuesta | Quién |
|---|---|---|---|
| U-P7A-1 | Rangos de los signos vitales en dos niveles | Los de §4.3: aviso amplio (prematuros a adultos mayores, atletas, fiebre alta, cardiopatía cianótica) y bloqueo solo de valores imposibles o errores de unidad | Aprobado por el usuario (D-052) |
| T-P7A-1 | Guardado automático a los 2 s, al cambiar de pestaña, al salir, al bloquear y al cerrar | Decidido | Claude |
| T-P7A-2 | Sustituir la ficha actual por el expediente con cuatro pestañas; los datos del paciente van en Resumen | Decidido | Claude |
| T-P7A-3 | Sección gineco-obstétrica visible para cualquier sexo, sin campos obligatorios | Decidido | Claude |
| T-P7A-4 | Visor dentro del contenido, que se cierra al bloquear y sin escribir a disco | Decidido | Claude |
| T-P7A-5 | Descripción de documento inmutable, de 1 a 120 caracteres, fuera de la huella | Decidido | Claude |
