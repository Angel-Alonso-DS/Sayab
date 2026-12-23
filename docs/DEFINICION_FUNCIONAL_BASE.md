# Sayab — Definición funcional base (independiente de la validación)

**Versión:** 0.1
**Fecha:** 13 de diciembre de 2026
**Alcance:** tareas B2 (mapa de pantallas), B3 (glosario) y B4 (flujos robustos) de `PLAN_EJECUCION.md`. Solo cubre lo que no depende de las respuestas de la doctora.
**Estado de todo el contenido:** **Propuesto** (A-005). Nada aquí es un requisito aprobado. Cada elemento remite a la matriz v0.3.

---

## 1. Mapa de pantallas y navegación (B2)

### 1.1 Navegación global (DO, D-003)

Menú lateral: **Inicio · Pacientes · Agenda**, y abajo **Perfil · Configuración · Cerrar sesión** (corrige la errata probable de DO, SEG-02). Encabezado con el título de la pantalla y el nombre del usuario.

### 1.2 Inventario

| ID | Pantalla o panel | Base | Trabajo de diseño | Depende de | Matriz |
|---|---|---|---|---|---|
| P-01 | Acceso | DA | Rediseñar con el estilo DO | — | SEG-01 |
| P-02 | Primer arranque (crear usuario y médico) | — | **Diseñar desde cero** | Q1 | DIS-16 |
| P-03 | Inicio | DO | Mantener | INI-02 (tarjeta extra) | INI-01 a INI-04 |
| P-04 | Pacientes (listado) | DO | Mantener; definir el panel de filtros | Q4 (filtro por antecedentes) | PAC-01 a PAC-04 |
| P-05 | Panel de filtros | DA | Rediseñar | Q4 | PAC-02 |
| P-06 | Registrar paciente | DA | Rediseñar; definir campos | Q3 | PAC-05 a PAC-10 |
| P-07 | Editar paciente | — | **Diseñar** (reutiliza P-06) | Q3 | PAC-11 |
| P-08 | Expediente: Resumen | DA | Rediseñar | Q3 | EXP-01 a EXP-04 |
| P-09 | Expediente: Consultas | DA | Rediseñar | Q2 | CON-08 |
| P-10 | Expediente: Antecedentes | DA | Rediseñar | Q4 | ANT-01 a ANT-05 |
| P-11 | Expediente: Documentos | DA | Rediseñar sin la ruta visible | Q7 | DOC-01 a DOC-05 |
| P-12 | Registrar antecedente | DA (vacío) | **Diseñar** | Q4 | DIS-21 |
| P-13 | Adjuntar documento | — | **Diseñar** | Q7 | DOC-01 |
| P-14 | Captura de consulta | DA | Rediseñar; definir formato | Q2 | CON-01 a CON-04, CON-10 |
| P-15 | Ver consulta y corregir o anular | — | **Diseñar** | Q2 | CON-05, CON-06 |
| P-16 | Agenda (semana / día) | DO | Mantener; corregir la columna de lunes | Q6 | AGE-01 a AGE-04 |
| P-17 | Agendar cita | DA | Rediseñar | Q3, Q6 | AGE-03 |
| P-18 | Detalle de cita, con reprogramar y cancelar | DA (parcial) | Completar acciones | Q6 | AGE-05 |
| P-19 | Perfil (con cambio de contraseña) | DA | Rediseñar; añadir cédula | — | PER-01 a PER-03 |
| P-20 | Configuración: respaldos | DA | Rediseñar; reducir alcance | Q5, Q8 | CFG-01 a CFG-05 |
| P-21 | Exportar o imprimir el expediente | — | **Diseñar** | Q7 | CON-09 |

### 1.3 Transiciones principales

```
Acceso ──► Inicio
Inicio ──► Agendar cita · Registrar paciente · Expediente (desde «Últimos pacientes»)
Pacientes ──► Expediente (clic en la fila; inferido) · Nueva consulta · Agendar cita · Registrar paciente
Expediente ──► Nueva consulta · Nueva cita · Editar · Archivar · Ver consulta · Registrar antecedente · Adjuntar documento · Exportar
Agenda ──► Detalle de cita ──► Iniciar consulta (crea una consulta ligada a la cita)
Consulta ──► Guardar borrador · Cerrar nota (Q2) ──► Expediente
Menú ──► Perfil · Configuración · Cerrar sesión
```

## 2. Glosario de dominio (B3)

| Término | Definición de trabajo | Fuente | Estado |
|---|---|---|---|
| Paciente | Persona atendida; entidad central | DK §6.1 | Documentado |
| Expediente | Conjunto de la información clínica y administrativa de un paciente | NOM-004 (INV-01); DA | Documentado |
| Historia clínica | Registro inicial completo: interrogatorio, exploración, diagnósticos, pronóstico, indicación terapéutica | NOM-004 6.1 | Documentado (norma); no modelado |
| Nota de evolución | Registro de cada atención posterior | NOM-004 6.2 | Documentado (norma) |
| Consulta | En DK, la «nota médica de una visita». Su relación con la historia clínica y la nota de evolución está por definir | DK §6.1; DIS-23 | Pendiente |
| Cerrar nota | Acto a partir del cual la nota ya no se edita y solo admite corrección o anulación | DK §5.2; Q2 | Propuesto |
| Corrección | Nota nueva enlazada que sustituye el contenido; la original se conserva marcada | DK §6.3 | Documentado |
| Anulación | Marca de que una nota fue un error, sin nota de reemplazo | DK §6.3 | Documentado |
| Cita | Entrada de agenda de un paciente | DK §6.1 | Documentado |
| Estado de cita | Pendiente, Realizada, No se presentó, Cancelada | DO | Observado; catálogo no aprobado |
| Franja | Intervalo horario de la agenda, ocupado o libre | DA | Observado |
| Antecedente | Información médica previa del paciente | DA; DK | Pendiente (estructura, Q4) |
| Documento | Archivo asociado a un paciente y, opcionalmente, a una consulta | DK §6.1 | Documentado |
| Archivar | Retirar al paciente de la lista activa sin borrar información | DK §5.4 | Documentado |
| Respaldo | Copia verificable de la base de datos y los documentos | DK §6.1 | Documentado |
| Restauración | Recuperar el sistema desde un respaldo | DK §1; DIS-03 | Contradictorio |
| Usuario | Cuenta de acceso | DK §6.1 | Documentado |
| Médico responsable | Profesional que respalda una nota (DK). No equivale al concepto de S15 | DK §5.6 | Documentado |
| Autor técnico | Usuario que capturó el registro | DK §5.6 | Documentado |
| Bitácora de auditoría | Registro de operaciones sensibles, separado del historial clínico | DK §5.3 | Documentado |
| Propuesta de IA | Registro sugerido por Huun o Kanan que requiere aprobación humana | S15 §4.1 | Histórico / por revalidar |

## 3. Flujos robustos (B4)

Estos flujos tienen la misma forma con cualquier respuesta a Q1–Q8. Los puntos que sí dependen de una respuesta se marcan ⛔.

### F-01 — Acceso y cierre de sesión

1. La persona introduce su usuario y contraseña (NOM-024 6.6.3).
2. Si son correctos, entra a Inicio. Si no, ve un mensaje genérico que no revela cuál de los dos datos falló.
3. «Cerrar sesión» vuelve a la pantalla de acceso y no deja información clínica visible.
4. ⛔ Recuperar una contraseña olvidada (DIS-15). Hay que decidirlo junto con el cifrado (C4).
5. ⛔ Bloqueo por intentos fallidos o por inactividad: no hay fuente que lo pida; se decide en C4.

**Criterios de aceptación (Propuesto):**
- CA-01.1: sin una autenticación válida no se puede ver ninguna pantalla con datos de pacientes.
- CA-01.2: el mensaje de error es el mismo para usuario inexistente y para contraseña incorrecta.
- CA-01.3: tras cerrar sesión, «atrás» o reabrir la ventana no muestra datos.
- CA-01.4: cada acceso exitoso y fallido queda en la bitácora, sin la contraseña.

### F-02 — Archivar y desarchivar paciente

1. Desde el Resumen del expediente, «Archivar paciente».
2. Confirmación explícita que explica que no se borra información.
3. Se registra la fecha de archivado (`archivado_en`) y una entrada en la bitácora.
4. El paciente deja de aparecer en Activos y aparece en Archivados; su expediente sigue consultable.
5. Desarchivar: la acción inversa, con confirmación y registro en la bitácora. Es **Propuesto**: ninguna fuente lo define (DIS-19).

**Criterios de aceptación:**
- CA-02.1: archivar no elimina ni modifica consultas, antecedentes, documentos ni citas pasadas.
- CA-02.2: los conteos Total / Activos / Archivados se actualizan.
- CA-02.3: ⛔ qué pasa con las citas futuras de un paciente archivado (Q6).

### F-03 — Crear y verificar un respaldo

1. Se dispara manualmente («Crear ahora») o al cerrar la aplicación (DA, CFG-03).
2. Incluye la base de datos completa en un estado consistente, la carpeta de documentos y un manifiesto con versión, fecha y checksums (DK §6.1; S15 §6.3 como referencia técnica).
3. Al terminar, el respaldo se **verifica**: se recalculan los checksums y se comprueba que la copia de la base se abre.
4. Se guarda un registro `Respaldo` con el resultado. Si falla, se avisa de forma visible.
5. ⛔ Destino, periodicidad, retención y cifrado (Q5).

**Criterios de aceptación:**
- CA-03.1: un respaldo marcado como correcto puede abrirse y contiene todos los pacientes y documentos que existían al crearlo.
- CA-03.2: modificar cualquier archivo del respaldo hace fallar la verificación.
- CA-03.3: un respaldo fallido nunca se presenta como correcto.

### F-04 — Restaurar (solo las invariantes de seguridad)

Se decida dentro o fuera de la aplicación (DIS-03), estas reglas son **Propuesto** para cualquier opción:
1. Antes de restaurar se crea automáticamente un respaldo del estado actual.
2. Se verifica el respaldo de origen antes de tocar nada.
3. La restauración es total o no ocurre: nunca queda a medias.
4. Requiere una confirmación explícita que indique la fecha del respaldo y lo que se reemplaza.

## 4. Siguiente paso

Las secciones bloqueadas (⛔) y los flujos clínicos (B6) esperan el bloque de validación.
