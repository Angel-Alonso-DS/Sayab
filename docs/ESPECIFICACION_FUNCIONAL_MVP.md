# Sayab — Especificación funcional del MVP

**Versión:** 0.2 (borrador para revisión)
**Fecha:** 22 de diciembre de 2026
**Cambios respecto a v0.1:** integra AUDB-01 a AUDB-33 (`auditoria/INFORME_AUDITORIA_FASE_B.md`). Se añaden RQ-39 a RQ-42 y RNF-09 y RNF-10, se marcan como «Propuesto (Claude)» las funciones que salen del análisis y no de una fuente, y se corrigen orígenes. La v0.1 se conserva en `historico/`.
**Estado de todo el contenido:** **Propuesto, con redacción por confirmar.** Se basa en las respuestas de la doctora (22-dic-2026), pero ninguna fila es un requisito aprobado hasta que el usuario confirme su redacción (decisión U-B).
**Complementa:** `DEFINICION_FUNCIONAL_BASE.md` (pantallas, glosario, flujos F-01 a F-04) y la matriz v0.3, que queda congelada como análisis de origen.
**Identificadores:** RQ-nn y RNF-nn. Las pantallas se citan como «pantalla P-nn» para no confundirlas con las preguntas P-nn de v1.7 [AUDB-29]. Los RQ y RNF, nuevos, para no reutilizar los RF-nn de v1.7 (regla de v1.7 §3.7). La correspondencia con v1.7 se indica en la columna «Origen».

**Claves de origen:** D-Qn = respuesta n de la doctora · DK = documentacion-Kanara · NOM-004 / NOM-024 = `INVESTIGACION_NORMATIVA.md` · DO/DA = diseños · v1.7 RF-nn = Sayab v1.7.

---

## 1. Descripción del producto (Propuesto)

Sayab es una aplicación de escritorio para el consultorio de una médica que trabaja sola, en una sola computadora. Le permite registrar a sus pacientes, llevar su historia clínica y sus notas de evolución, mantener sus antecedentes, organizar su agenda y guardar sus estudios. Funciona sin Internet. Protege la información con contraseña, bitácora y respaldos cifrados que la propia doctora puede guardar en la nube y restaurar. Su interfaz sigue el diseño oficial de Kanara. Las herramientas de IA (Huun y Kanan) se incorporarán en una fase posterior, de forma opcional.

## 2. Alcance

| Incluido en el MVP | Fase posterior | Fuera del MVP (descartado para el MVP reorientado; requiere U-A) |
|---|---|---|
| Pacientes; expediente; historia clínica; notas de evolución; antecedentes; citas; documentos (PDF e imágenes); captura manual de información histórica (RQ-39); acceso con contraseña; bitácora; respaldos cifrados con restauración guiada | Huun y Kanan (D-010), incluido RF-34 como principio para entonces; exportación del expediente si U-E la difiere | Varios usuarios, perfiles y roles avanzados (RBAC/ReBAC/ABAC); médicos secundarios; Break-glass; habilitación profesional; modo servidor y sincronización; avisos a pacientes; recetas; facturación; telemedicina; inventario; laboratorios; apps móviles; portal; multi-clínica; búsqueda y filtro por enfermedad; preferencias de apariencia; ruta de BD configurable; ruta visible de los documentos [AUDB-30] |

## 3. Requisitos funcionales

### 3.1 Pacientes

| ID | Requisito | Origen | Criterio de aceptación |
|---|---|---|---|
| RQ-01 | Sayab debe permitir dar de alta un paciente con nombre(s) y apellidos en campos separados (al menos un apellido), sexo, fecha de nacimiento, tipo de sangre y teléfono como datos obligatorios, y CURP, correo y dirección como opcionales. | D-Q3b (cinco opciones marcadas); DA; v1.7 RF-01 [AUDB-01, AUDB-02] | No se puede completar un alta sin los datos obligatorios; se admite un paciente con un solo apellido; los opcionales pueden quedar vacíos. |
| RQ-02 | Sayab debe permitir crear un paciente con solo nombre y teléfono al agendar una cita, marcado como «datos incompletos» hasta completar su alta. | D-Q3a; N-05 | El alta se completa al iniciar la primera consulta (F-07); como salvaguarda, no se puede cerrar la historia clínica sin completarla (Propuesto (Claude)) [AUDB-22]. |
| RQ-03 | Sayab debe permitir actualizar los datos personales de un paciente y registrar el cambio en la bitácora. | DIS-14; v1.7 RF-01 | Cada cambio guarda quién, cuándo y qué campo cambió. |
| RQ-04 | Sayab debe permitir buscar pacientes por nombre (y, como Propuesto (Claude), por teléfono) y listarlos como activos o archivados, con paginación. | D-Q4b; DO-Pacientes; DO-Agenda (búsqueda por teléfono) [AUDB-21] | La búsqueda encuentra pacientes por coincidencia parcial de nombre o apellido. |
| RQ-05 | Sayab debe permitir archivar un paciente sin eliminar ni alterar su información, y desarchivarlo (Propuesto (Claude)). | DK §5.4; DA; NOM-004 5.4 | Ver F-02. |
| RQ-06 | Sayab debe advertir de un posible duplicado al registrar un paciente con un nombre y teléfono iguales a los de uno existente. | Propuesto (Claude), integridad | La advertencia no impide continuar. |

**Excluidos por respuesta:** código de expediente visible (D-Q3c) y búsqueda o filtro por enfermedad (D-Q4b). Los demás filtros del diseño anterior (edad, sexo, última consulta) no se preguntaron; quedan para la revisión de la pantalla P-05 [AUDB-05].

### 3.2 Expediente, historia clínica y notas

| ID | Requisito | Origen | Criterio de aceptación |
|---|---|---|---|
| RQ-07 | Sayab debe mostrar el expediente de cada paciente con Resumen, Consultas (historia clínica y notas de evolución, en orden cronológico), Antecedentes y Documentos. | DA; DK; v1.7 RF-04 [AUDB-13] | Las cuatro secciones son accesibles desde el expediente. |
| RQ-08 | Sayab debe permitir elaborar una **historia clínica** por paciente, en apartados: padecimiento actual, interrogatorio por aparatos y sistemas, exploración física, signos vitales, resultados de estudios previos, diagnóstico(s), pronóstico e indicación terapéutica. Los antecedentes se capturan en su propia sección (3.3). | D-Q2a; NOM-004 6.1 | Plantilla de apartados por confirmar con la doctora (V2-2). |
| RQ-09 | Sayab debe permitir elaborar **notas de evolución** en apartados: motivo, evolución e interrogatorio, exploración física, signos vitales, resultados relevantes, diagnóstico(s), tratamiento e indicaciones, plan y pronóstico. | D-Q2a–b; NOM-004 6.2; DA | Plantilla por confirmar (V2-2). |
| RQ-10 | Sayab debe permitir guardar la historia clínica y las notas como **borrador**, retomarlas después y **cerrarlas explícitamente**; una vez cerradas no pueden modificarse. El cierre funciona como la firma de la nota: registra quién, cuándo y una huella (hash) del contenido (Propuesto (Claude), INV-03; mecanismo definitivo pendiente de revisión jurídica). | D-Q2c; DK §5.2; NOM-004 5.10–5.11; v1.7 RF-08, RF-09 [AUDB-32] | Una nota cerrada no admite cambios; un borrador sí; cualquier alteración posterior del contenido cerrado se detecta por el hash. |
| RQ-11 | (Propuesto (Claude)) Sayab debe mostrar en Inicio y en el expediente las notas que siguen abiertas. | N-03, derivado de D-Q2c | Cada borrador aparece en «Notas por cerrar» hasta que se cierra. |
| RQ-12 | Sayab debe registrar en cada nota la fecha y hora de creación y de cierre, y el nombre y la cédula profesional de quien la elabora. | NOM-004 5.10; DK §5.6; v1.7 RF-05 | La nota cerrada muestra estos datos. |
| RQ-13 | Sayab debe permitir **corregir** una nota cerrada mediante una nota nueva enlazada que conserve la original, y **anularla** indicando un motivo. | DK §6.3; v1.7 RF-09 | La original sigue visible, marcada como corregida o anulada. |
| RQ-14 | Sayab debe registrar presión arterial, frecuencia cardiaca, frecuencia respiratoria, temperatura, saturación de oxígeno, peso y talla, y **calcular automáticamente el IMC**. | D-Q2d | Con peso y talla capturados, el IMC aparece calculado. |

### 3.3 Antecedentes

| ID | Requisito | Origen | Criterio de aceptación |
|---|---|---|---|
| RQ-15 | Sayab debe permitir registrar antecedentes heredofamiliares. | D-Q4a; NOM-004 6.1.1 | — |
| RQ-16 | Sayab debe permitir registrar antecedentes personales patológicos: alergias, enfermedades crónicas, cirugías, hospitalizaciones, transfusiones y traumatismos. | D-Q4a; DK | Cada tipo puede tener varias entradas con fecha y descripción. |
| RQ-17 | Sayab debe ofrecer una **plantilla gineco-obstétrica**: menarca, ciclos, FUR, IVSA, gestas, partos, cesáreas, abortos, método de planificación familiar, parejas sexuales e ITS. | D-Q4a; comentario de la doctora | La plantilla no exige campos que no apliquen (v1.7 RF-08). |
| RQ-18 | Sayab debe conservar el **historial completo** de estudios de Papanicolaou y mastografía (fecha y resultado). | D-Q4c; DK | Un estudio nuevo no sustituye a los anteriores. |
| RQ-19 | (Propuesto (Claude)) Sayab debe conservar el historial de cambios de los antecedentes, sin borrado físico. | DK §5.4; v1.7 RF-03 | Un antecedente retirado sigue consultable en su historial. |

### 3.4 Agenda y citas

| ID | Requisito | Origen | Criterio de aceptación |
|---|---|---|---|
| RQ-20 | Sayab debe permitir agendar una cita con paciente, fecha y hora, con una duración fija (configurable: Propuesto (Claude), hasta conocer el valor, V2-1). | D-Q6; N-04; v1.7 RF-07 | La duración aplica igual a todas las citas. |
| RQ-21 | Sayab debe mostrar la agenda por semana y por día, y la lista de citas de hoy. | DO | — |
| RQ-22 | Sayab debe permitir reprogramar y cancelar citas. | D-Q6 | Reprogramar conserva el historial en la bitácora. |
| RQ-23 | Sayab debe manejar los estados Pendiente, Realizada, No se presentó y Cancelada. | D-Q6; DO | Ver §5.2. |
| RQ-24 | Sayab debe permitir iniciar una nota desde una cita y marcar esa cita como Realizada. | DA | — |
| RQ-25 | Sayab debe advertir al agendar en un horario ya ocupado. | Propuesto (Claude) | La advertencia no impide agendar. |

### 3.5 Documentos

| ID | Requisito | Origen | Criterio de aceptación |
|---|---|---|---|
| RQ-26 | Sayab debe permitir adjuntar archivos PDF, JPG y PNG al expediente de un paciente y, opcionalmente, a una nota. | D-Q7b; DK; v1.7 RF-24 | Otros formatos se rechazan con un mensaje claro. |
| RQ-27 | Sayab debe permitir consultar los documentos adjuntos. Hacerlo **dentro** de la aplicación, en vez de con el visor del sistema, es Propuesto (Claude) y condiciona la elección del stack. | DA; H §5.7 [AUDB-06] | — |
| RQ-28 | (Propuesto (Claude)) Sayab debe permitir retirar un documento adjuntado por error, indicando un motivo y sin borrarlo físicamente. | DIS-20; DK §5.4 | El documento retirado no aparece por defecto, pero se conserva. |

### 3.6 Inicio, perfil y configuración

| ID | Requisito | Origen | Criterio de aceptación |
|---|---|---|---|
| RQ-29 | Sayab debe mostrar en Inicio la agenda de hoy, la próxima cita, las citas pendientes, los últimos pacientes y las notas por cerrar. | DO; RQ-11 | — |
| RQ-30 | Sayab debe permitir a la usuaria mantener su nombre, su cédula profesional y su contraseña. | DA; DK | — |
| RQ-31 | Sayab debe limitar la configuración a los respaldos y la duración de la cita. | D-Q8 | No hay preferencias de apariencia ni de ruta de base de datos. |

### 3.7 Seguridad y respaldos

| ID | Requisito | Origen | Criterio de aceptación |
|---|---|---|---|
| RQ-32 | Sayab debe exigir usuario y contraseña para acceder. | NOM-024 6.6.3; v1.7 RF-12 | Ver F-01. |
| RQ-33 | (Propuesto (Claude)) Sayab debe ofrecer un medio para recuperar el acceso si se olvida la contraseña, sin perder la información. | DIS-15; R-02 | Diseño en C4. |
| RQ-34 | Sayab debe registrar en una bitácora los accesos y las operaciones sensibles: alta y edición de pacientes, cierre, corrección y anulación de notas, archivado, documentos, respaldos y restauraciones. | DK §5.3; NOM-024 6.6.1; v1.7 RF-27 | La bitácora no contiene contenido clínico. |
| RQ-35 | Sayab debe crear respaldos automáticos al cerrar la aplicación y manuales cuando se pidan, **cifrados**, en una carpeta elegida por la usuaria (por ejemplo, una carpeta sincronizada con su servicio de nube). | D-Q5; DA; N-02 | Ver F-03. Un respaldo nunca sale de la computadora sin cifrar. |
| RQ-36 | Sayab debe verificar cada respaldo y avisar si falla. | DK; F-03 | — |
| RQ-37 | Sayab debe permitir **restaurar** un respaldo dentro de la aplicación, con una guía paso a paso. | D-Q5; DK §1 | Ver F-04. Además, se puede instalar Sayab en **otra computadora** y restaurar ahí el último respaldo de la nube con la clave del respaldo. Sin esa clave, el respaldo es irrecuperable, por eso el diseño de C4/C5 debe incluir una forma de conservarla fuera de la computadora [AUDB-33]. |
| RQ-38 | (Pendiente de U-E) Sayab debe permitir exportar el expediente de un paciente a PDF. | NOM-024 6.6.6 (según la paráfrasis; su obligatoriedad está pendiente de revisión jurídica); N-01; v1.7 RF-26 [AUDB-08] | — |
| RQ-39 | Sayab debe permitir capturar manualmente información clínica histórica o externa (por ejemplo, de expedientes previos), distinguiendo la fecha del acto original de la fecha de captura. | v1.7 §3.5 y §14 (captura manual sin Huun); v1.7 RF-10 (parte no relacionada con perfiles); ANT-06 [AUDB-07] | Propuesto; volumen y necesidad por confirmar (V2-5). |
| RQ-40 | (Propuesto (Claude)) Sayab debe permitir a la usuaria consultar la bitácora. | v1.7 RF-28 adaptado a una usuaria [AUDB-12] | — |
| RQ-41 | (Propuesto (Claude)) Sayab debe guiar el primer arranque: crear la cuenta y registrar el nombre y la cédula profesional de la médica. | DIS-16; pantalla P-02 [AUDB-31] | Sin cuenta creada no se accede a ninguna función. |
| RQ-42 | (Pendiente de revisión jurídica) Apoyo técnico para el consentimiento, el aviso de privacidad y los derechos ARCO, incluida la tensión entre la cancelación y la conservación de 5 años. | DK §4.5; SEG-07; DIS-25; INV-05 [AUDB-09] | — |

## 4. Requisitos no funcionales

| ID | Requisito | Origen |
|---|---|---|
| RNF-01 | Todas las funciones clínicas operan sin Internet. La copia del respaldo a la nube la hace el servicio de sincronización de la usuaria, externo a Sayab (diseño Propuesto (Claude)). | DK §5.1; D-Q5 |
| RNF-02 | Los datos se cifran en reposo, siempre que exista un mecanismo de recuperación aprobado (C4). | DK §4.3; R-02 |
| RNF-03 | No hay contenido clínico en logs, archivos temporales ni mensajes de error. | v1.7 §7.4 y §8.2; H §8 [AUDB-20] |
| RNF-04 | Nunca se borran físicamente datos clínicos desde la interfaz. | DK §5.4; NOM-004 5.4 |
| RNF-05 | Plataforma objetivo: Windows 11 (por confirmar con el equipo de la doctora). | DK §1 |
| RNF-06 | La interfaz sigue el diseño oficial (`GUIA_VISUAL_PRELIMINAR.md`). | D-003 |
| RNF-07 | La arquitectura permite añadir la IA más adelante sin modificar las reglas clínicas, y la aplicación funciona sin IA. | D-007; D-010; v1.7 §5.4 (contrato aislado) |
| RNF-08 | Los documentos se guardan en disco con hash, fuera de la base de datos. | DK §6.3; v1.7 RF-25 |
| RNF-09 | (Propuesto (Claude)) Autorización con un esquema de roles simple: un único rol, «médica», con todos los permisos. La aplicación de NOM-024 6.6.4 a este caso se confirma en la revisión jurídica. | INV-02 [AUDB-32] |
| RNF-10 | Sayab no declara cumplimiento normativo, pero su modelo y sus flujos no deben impedir cumplirlo más adelante. | v1.7 §8.3; H §1.1.12 [AUDB-32] |

## 5. Estados

### 5.1 Paciente
`Datos incompletos` → `Activo` (al completar el alta) ↔ `Archivado` (archivar y desarchivar, con confirmación y registro en la bitácora).

### 5.2 Cita
| Desde | Hacia | Disparador |
|---|---|---|
| Pendiente | Pendiente | Reprogramar (cambia fecha y hora; se registra en la bitácora) |
| Pendiente | Realizada | Iniciar nota desde la cita, o marcarla manualmente |
| Pendiente | No se presentó | Marcar manualmente |
| Pendiente | Cancelada | Cancelar |
Al archivar un paciente con citas pendientes, Sayab pregunta si se cancelan (Propuesto).

### 5.3 Historia clínica y nota de evolución
`Borrador` → `Cerrada` → (`Corregida` con nota enlazada | `Anulada` con motivo). Un borrador se puede descartar (Propuesto: queda registrado en la bitácora sin conservar su contenido; **por confirmar** con la revisión jurídica, porque un borrador podría considerarse parte del expediente).

## 6. Modelo de información: cambios respecto de DK

| Entidad (DK) | Cambio propuesto | Origen |
|---|---|---|
| `Paciente` | `nombre_completo` → nombres, apellido paterno, apellido materno (al menos uno); + tipo de sangre, CURP, correo y dirección (opcionales), estado «datos incompletos». **Tabaquismo** → antecedentes personales patológicos (NOM-004 6.1.1) [AUDB-19]; religión → antecedentes no patológicos, por confirmar (V2-2) | D-Q3 |
| `Consulta` | Se distinguen dos tipos: historia clínica y nota de evolución (una entidad con tipo, o dos; se decide en C3); + apartados de RQ-08 y RQ-09; + SpO₂; IMC calculado; estados de §5.3; fecha de cierre | D-Q2; NOM-004 |
| `InformacionGinecoObstetrica` | + ciclos, IVSA, cesáreas, abortos, método de planificación familiar, parejas sexuales, ITS | D-Q4 |
| `EventoMedicoPrevio` | Tipos: cirugía, hospitalización, transfusión, traumatismo (ya en DK) | D-Q4a |
| Nueva: antecedente heredofamiliar | Entradas por padecimiento y parentesco (forma por confirmar) | D-Q4a; NOM-004 |
| `Cita` | Sin motivo ni notas; + fecha de reprogramación en la bitácora; duración global en la configuración | D-Q6 |
| `Documento` | + nombre visible, tipo, fecha, estado (vigente o retirado), motivo de retiro | RQ-26 a RQ-28 |
| `Usuario` / `Medico` | Una sola usuaria en el MVP; se conserva la separación entre autor técnico y médico responsable (DK §5.6) porque cuesta poco | D-Q1 |
| `Respaldo` | + destino, cifrado (sí/no), resultado de la verificación | RQ-35, RQ-36 |
| Nueva: configuración | Duración de la cita, carpeta y opciones de respaldo | RQ-31 |

## 7. Flujos clínicos (B6)

**F-05 Agendar una cita.** Agenda o Inicio → «Agendar cita» → buscar al paciente; si no existe, «Paciente nuevo» con nombre y teléfono (RQ-02) → fecha y hora (con aviso si el horario está ocupado, RQ-25) → la cita queda Pendiente.

**F-06 Reprogramar o cancelar.** Detalle de la cita → «Reprogramar» (nueva fecha y hora) o «Cancelar» (confirmación) → se registra en la bitácora.

**F-07 Primera atención.** Desde la cita o el expediente → si el paciente tiene datos incompletos, se completa el alta (RQ-01) → antecedentes (3.3) → historia clínica en borrador (RQ-08) → «Cerrar» cuando esté completa → la cita pasa a Realizada.

**F-08 Atención subsecuente.** Desde la cita o el expediente → nota de evolución en borrador (RQ-09) con signos e IMC → «Cerrar».

**F-09 Retomar una nota abierta.** Inicio, «Notas por cerrar» → abrir el borrador → completar → «Cerrar».

**F-10 Corregir o anular.** Expediente → nota cerrada → «Corregir» (abre una nota nueva enlazada, prellenada con el contenido original) o «Anular» (motivo obligatorio).

**F-11 Adjuntar un estudio.** Expediente → Documentos → «Adjuntar» → elegir el archivo PDF o imagen → nombre y fecha del estudio → opcionalmente, ligarlo a una nota.

**F-12 Respaldo y restauración.** Ver F-03 y F-04 en `DEFINICION_FUNCIONAL_BASE.md`, añadiendo el cifrado y la guía para una persona no técnica (RQ-35 a RQ-37).

## 8. Pantallas afectadas

Respecto de `DEFINICION_FUNCIONAL_BASE.md` §1.2: la **pantalla P-05** (filtros) se reduce: sale el filtro por antecedentes y los demás quedan por validar [AUDB-05]. La **pantalla P-21** (exportar) queda pendiente de U-E [AUDB-04]; **se añaden** la sección «Notas por cerrar» en P-03 y la historia clínica como variante de P-14; **P-20** se reduce a respaldos y duración de la cita.

## 9. Reclasificación de v1.7

Detalle en `COTEJO_HANDOFF_V1.7.md` §3. **Requiere la decisión U-A.**

## 10. Preguntas pendientes

**Para la doctora (V2):**
- V2-1: ¿cuánto dura una cita?
- V2-2: ¿están bien los apartados propuestos para la historia clínica (RQ-08) y la nota de evolución (RQ-09)? ¿Qué antecedentes no patológicos registra?
- V2-3: ¿qué servicio de nube usa (Google Drive, OneDrive, Dropbox, iCloud)?
- V2-4: en el tipo de sangre, ¿se debe permitir «no lo sabe»?
- V2-5: ¿tiene expedientes previos, en Word o en papel, que quiera pasar al programa? ¿Cuántos, aproximadamente? (RQ-39)

**Para el usuario:**
- U-A: aprobar la reclasificación de v1.7 (descartar para el MVP lo multiusuario y lo relacionado con servidor).
- U-B: confirmar la redacción de esta especificación.
- U-C: elegir la tecnología, según la comparación.
- U-D: ¿sigue vigente el objetivo de portafolio?
- U-E: exportación a PDF (N-01).
- U-F: encargar la revisión jurídica (RQ-42, uso de la nube y NOM-024) antes de usar el sistema con pacientes reales.
