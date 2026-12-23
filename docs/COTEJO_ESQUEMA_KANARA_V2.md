# Sayab — Cotejo del repositorio Kanara y de su esquema v2

**Versión:** 0.1
**Fecha:** 22 de diciembre de 2026
**Fuente:** `github.com/AngelAlonsoDS/Kanara`, clonado en solo lectura el 22-dic-2026. Último commit: 21-ago-2026, «Core». Copia del esquema en `fuentes/Kanara-AppDatabase-v2.sq`.
**Cierra:** A8 (inspección del repositorio) y, en parte, DIS-22 (esquema completo del modelo).

## 1. Estado real del repositorio

| Elemento | Hallazgo |
|---|---|
| Estructura | Kotlin Multiplatform con dos módulos (`shared` con commonMain/jvmMain/commonTest/jvmTest, y `desktopApp`). Compose Multiplatform 1.11.1, Kotlin 2.4.10, SQLDelight 2.0.2 |
| Código Kotlin | ~250 líneas: andamiaje (Greeting, Splash, pantalla de error, `App.kt`), `PatientDTO` y la fábrica del driver JDBC. **No hay consultas SQL con nombre ni uso del modelo de paciente: el CRUD que describes no está en el último commit** |
| Base de datos | `~/.kanara/kanara.db`, **sin cifrado**, con `PRAGMA foreign_keys=ON` |
| **Esquema SQL v2** | 321 líneas. Su cabecera dice que fue corregido según una «AUDITORÍA FINAL DEL ESQUEMA (ver .md adjunto)»; ese `.md` no está en el repositorio |

**Conclusión:** el activo reutilizable es el **esquema**, no el código Kotlin. El esquema es SQL estándar de SQLite, con triggers y CHECK, así que **sirve con cualquier stack** que use SQLite (Java/JDBC, TypeScript, Rust).

## 2. Esquema v2 frente a la especificación del MVP

| Tema | Esquema Kanara v2 | Especificación MVP v0.2 / doctora | Resultado |
|---|---|---|---|
| Nombre | `nombre`, `apellido_paterno` NOT NULL, `apellido_materno` opcional | RQ-01: apellidos separados, al menos uno | **Coincide** |
| Datos del alta | `sexo` (M/F/O) y `fecha_nacimiento` NOT NULL; `curp` opcional y UNIQUE; teléfono, email y dirección opcionales | RQ-01: teléfono obligatorio; CURP, correo y dirección opcionales | Casi coincide; el teléfono pasa a obligatorio en el alta completa |
| Paciente mínimo al agendar | No existe: el esquema exige sexo y fecha de nacimiento | RQ-02: solo nombre y teléfono, estado «datos incompletos» (D-Q3a) | **Conflicto:** hay que relajar los NOT NULL o añadir el estado |
| Tipo de sangre | `ficha_clinica.grupo_sanguineo` con opción **«desconocido»** | RQ-01 obligatorio; V2-4 pregunta si se permite «no lo sabe» | El esquema ya lo anticipaba |
| Antecedentes | Tabla `antecedentes` tipada: heredofamiliar, personal patológico, personal no patológico, quirúrgico, hospitalización, traumatismo, transfusión, otro | D-Q4a: exactamente esos tipos | **Coincide de forma notable** |
| Alergias | Tabla propia (sustancia, reacción, severidad) | RQ-16 | Coincide |
| Hábitos | `ficha_clinica`: tabaquismo, alcoholismo, toxicomanías | NOM-004 6.1.1 (antecedentes personales patológicos) | Coincide |
| Gineco-obstétricos | `ficha_clinica`: menarca, gestas, partos, cesáreas, abortos, método anticonceptivo | RQ-17 añade ciclos, FUR, IVSA, parejas sexuales, ITS | **Ampliar** |
| Estudios PAP/mastografía | No existen | RQ-18: historial completo (D-Q4c) | **Falta** la tabla |
| Historial de antecedentes y ficha | `ficha_clinica` se sobrescribe (`actualizado_en`); los antecedentes no tienen fecha de retiro | RQ-19: historial sin borrado físico | **Falta** |
| Notas: borrador y cierre | `consultas.estado` abierta/cerrada; `fecha_cierre` y `firmada_por`; CHECK de consistencia; **triggers que bloquean UPDATE y DELETE de una consulta cerrada** | RQ-10 (D-Q2c) | **Coincide**, con inmutabilidad a nivel de motor: la implementación más sólida de todas las fuentes |
| Historia clínica vs nota de evolución | Una sola tabla `consultas`, sin tipo | RQ-08 / RQ-09 (D-Q2a) | **Falta** el tipo y los apartados de la historia clínica |
| Corrección | Tabla `notas_correccion` (adenda de texto ligada a la consulta) | RQ-13: nota nueva enlazada; DK: `corrige_consulta_id` | **Dos modelos distintos** (adenda frente a nota sustituta): decidir en C3 |
| Anulación | No existe | RQ-13 | **Falta** |
| Huella del contenido al cerrar | No existe | RQ-10 (Propuesto) | **Falta** |
| Signos vitales | Tabla 1:1 con la consulta: PA, FC, FR, temperatura, peso, talla, SpO₂ | RQ-14 (D-Q2d); DK los ponía como columnas | Coincide con la doctora; el IMC se calcula, no se guarda |
| Citas | Estados agendada / completada / cancelada / no_asistio (= los 4 del diseño oficial); `motivo_cancelacion`; **índice único parcial que impide el traslape** | RQ-20 a RQ-25; la doctora no usa motivo ni notas | Coincide. Diferencia: el esquema **bloquea** el traslape y RQ-25 solo **advierte**. Decidir en C3 |
| Documentos | Hash SHA-256, MIME, tamaño, `activo` (archivar, no borrar), `consulta_id` opcional | RQ-26 a RQ-28 | Coincide; falta el motivo de retiro |
| Respaldos | Tabla `backups` (tipo, alcance, hash, versión de app y de esquema, estado) | RQ-35 a RQ-37 | Coincide en parte; faltan los campos de cifrado, destino y verificación |
| Usuarios y bitácora | `usuarios` (rol admin/medico), `sesiones` (con cierre por inactividad), `registro_actividad` | RQ-32, RQ-34, RQ-40 | Coincide. **Riesgo:** `registro_actividad.detalle` es texto libre y no debe contener datos clínicos (RNF-03) |
| Identificadores | INTEGER AUTOINCREMENT | DK: ULID; v1.5: UUID | Tres versiones distintas: decidir en C3 (TRV-03) |
| Vista de pacientes | Filtros por nombre, sexo, edad y fecha de última cita | Pregunta 6 del formulario 2 | El esquema ya contemplaba esos filtros |

## 3. Implicaciones

1. **La Fase C (C3) debe partir de este esquema**, no del diagrama ER resumido de DK, aplicando los cambios marcados como «Falta», «Ampliar» y «Conflicto».
2. La inmutabilidad por triggers es portable y se conserva con cualquier stack.
3. Pregunta menor para el usuario: ¿existe todavía el `.md` de la «auditoría final del esquema»?
