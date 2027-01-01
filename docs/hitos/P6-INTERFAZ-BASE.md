# Hito P6 — Interfaz base, acceso y agenda

**Rama:** `hito/p6-interfaz-base` (desde `dev`, con P5 fusionado) · **Aprobado por el usuario:** 30-dic-2026 (D-038)
**Diseño:** `docs/DISENO_INTERFAZ.md` (v0.2), que se copia al repositorio en este hito.
**Propósito:** la primera interfaz de Sayab en JavaFX, que sirve de **prototipo para el Formulario 3** de la doctora: estructura de la aplicación, primer arranque, inicio de sesión, bloqueo, Inicio, pacientes y agenda propia.
**Requisitos:** RQ-01 a RQ-06, RQ-11, RQ-20 a RQ-25, RQ-32, RQ-33, RQ-35 (al cerrar y al bloquear), RQ-36 (avisos) y RQ-41. Inicio (RQ-29) va como prototipo, sin aprobar.

## Antes de escribir código

Presentar un **plan breve** y **esperar la aprobación del usuario**. El plan debe incluir:
- los paquetes y las clases principales;
- cómo se garantiza que nada de la base corra en el hilo de JavaFX;
- cómo se reemplaza el contenido al bloquear y se conserva lo escrito;
- el modelo de geometría de la agenda;
- las dependencias y versiones que se reintroducen;
- cualquier choque con el diseño o con la especificación.

## Alcance

1. **Dependencias:** vuelven JavaFX y AtlantaFX (D-031), con las versiones de P0 o la más cercana compatible, documentando el motivo. CalendarFX y PDFBox no vuelven: el visor de documentos llega en P7. Además:
   - tarea `run` con `SAYAB_HOME=build/dev-data`;
   - tarea de capturas;
   - vuelve `windows-package.yml` (MSI y app-image, aún sin firma), basado en el de `poc-javafx`, con las mismas prácticas.
2. **Estructura (§2 del diseño):**
   - menú lateral: Inicio, Pacientes y Agenda arriba; Cerrar sesión abajo. Perfil y Configuración aparecen como entradas «Próximamente» hasta P8;
   - encabezado con el título de la pantalla y el nombre de la médica;
   - un hilo de trabajo para todo lo que toca la base o el disco, y un indicador mientras una operación tarda;
   - avisos con los mensajes fijos de las capas.
3. **Ciclo de la sesión (§3):** arranque con `recoverInterrupted`; primer arranque desde cero o restaurando; inicio de sesión con recuperación; cuarentena de huérfanos y avisos al entrar; bloqueo a los 10 min que **sustituye** el contenido; respaldo en segundo plano al primer bloqueo del día; cierre con borrador guardado y respaldo con progreso.
4. **Primer arranque (P-02):**
   - el código de recuperación se muestra una vez y se confirma tecleando dos grupos al azar; sin confirmarlo no se avanza;
   - la carpeta de respaldo se propone desde `%OneDrive%`;
   - la política de contraseña se explica mientras se escribe.
5. **Inicio de sesión (P-01):**
   - el usuario aparece ya escrito y el mensaje de error es genérico;
   - durante la espera tras varios fallos se muestra cuánto falta;
   - tras recuperar con el código, se sugiere regenerarlo (la acción llega en P8; aquí solo el aviso).
6. **Inicio (P-03):** citas de hoy, notas por cerrar (RQ-11) y avisos (respaldo atrasado, documentos faltantes o dañados).
7. **Pacientes:**
   - búsqueda y lista paginada sin filtros (P-04);
   - alta incompleta o completa, con aviso de posible duplicado (P-06);
   - ficha resumen (P-08). La edición (P-07) llega en P7.
8. **Agenda (§5):**
   - componente propio, vistas Semana y Día, de 7:00 a 20:00, con desplazamiento a la hora actual o a la primera cita;
   - clic en un hueco libre → Agendar, con la hora redondeada a 10 min; clic en una cita → Detalle;
   - **sin arrastrar**;
   - estados con los colores de U-UI-2 y una señal que no depende del color;
   - Agendar (P-17) con un paciente existente o uno nuevo mínimo;
   - el Detalle (P-18) permite reprogramar, cancelar, marcar «no se presentó» y marcar realizada;
   - el horario ocupado muestra el mensaje de RQ-25.
9. **Estilo (§6):**
   - paleta y forma de la guía, con los ajustes de U-UI-2 y la fuente «System»;
   - ventana mínima de 1280×720 lógicos; si la pantalla es más chica, se muestra un aviso.

## Fuera de alcance

Notas, antecedentes, documentos y visor (P7) · Perfil, Configuración, restaurar en la misma computadora y confirmar un documento perdido (P8) · firma de código y asistente del instalador (P9) · TestFX (U-UI-4) · dependencias no listadas.

## Criterios de aceptación

| ID | Criterio | Método |
|---|---|---|
| P6-01 | Sin instalación se abre el primer arranque; con instalación, el inicio de sesión; `recoverInterrupted` se llama antes | T (modelo de vista) |
| P6-02 | Primer arranque desde cero: no se avanza sin confirmar el código; al terminar hay sesión abierta y carpeta de respaldo elegida | T + P |
| P6-03 | Primer arranque restaurando: con la contraseña del respaldo o con el código se entra a los datos restaurados | T + P |
| P6-04 | Inicio de sesión: mensaje genérico, espera con cuenta atrás, recuperación con el código y aviso de regenerarlo | T + P |
| P6-05 | Bloqueo a los 10 min con `Clock`: la escena solo contiene la pantalla de bloqueo; al desbloquear se recupera lo escrito; se registra el acceso; respaldo en segundo plano al primer bloqueo del día | T + P |
| P6-06 | Al cerrar: se guarda el borrador, se hace el respaldo con progreso y, si falla, se puede cerrar igual | T + P |
| P6-07 | Ninguna llamada a la base ni al disco ocurre en el hilo de JavaFX (una comprobación que falla en las pruebas si ocurre) | T |
| P6-08 | Inicio muestra las citas de hoy, las notas por cerrar y los avisos | T + I |
| P6-09 | Pacientes: búsqueda sin distinguir acentos, paginación, alta incompleta y completa, aviso de duplicado y ficha resumen | T + P |
| P6-10 | Agenda: la geometría (posición y altura de los bloques, citas que se tocan, cambio de semana, rango de 7:00 a 20:00) se prueba sin dibujar; clic en un hueco → Agendar con la hora redondeada; clic en una cita → Detalle; no hay arrastre | T |
| P6-11 | Agendar, reprogramar, cancelar, «no se presentó» y realizada desde la interfaz; un horario ocupado muestra el aviso y no cambia nada | T + P |
| P6-12 | Los contrastes de U-UI-2 se calculan en una prueba a partir de las variables de CSS (≥ 4.5:1); Cancelada lleva tachado | T + I |
| P6-13 | Ventana mínima de 1280×720; con una pantalla lógica más chica aparece el aviso | T + P |
| P6-14 | Ningún dato clínico ni secreto en logs ni mensajes al recorrer todas las pantallas con datos de prueba | T |
| P6-15 | `windows-test` y `windows-package` en verde; artefactos MSI y app-image | P |
| P6-16 | Prueba manual del usuario en Windows con la lista del informe (acceso, bloqueo, agenda, pacientes, cierre con respaldo) | P |
| P6-17 | Informe con capturas de cada pantalla, la lista de prueba manual y la trazabilidad | I |

## Reglas para Claude Code

- Plan primero; código solo después de la aprobación.
- Si algo choca con el diseño o con la especificación, parar y preguntar.
- Copiar `DISENO_INTERFAZ.md` a `docs/` y actualizar «Hito en curso» y la sección «Stack» de `CLAUDE.md` con las dependencias de interfaz.
- Commits pequeños con el script firmado; sin push.
