# Hito P6b — Alineación visual y correcciones de la prueba manual

**Rama:** `hito/p6b-alineacion-visual`, creada desde `hito/p6-interfaz-base`. P6 no se fusiona en `dev` hasta cerrar P6b.
**Diseño:** `docs/DISENO_VISUAL.md` (se copia en este hito).
**Propósito:** que el prototipo siga el diseño oficial de Figma antes de que lo pruebe la doctora, y corregir lo encontrado en la prueba manual de P6 en Windows.

## Antes de escribir código

Presentar un **plan breve** y esperar la aprobación. El plan debe incluir:
- de dónde salen las fuentes (archivos estáticos de Nunito y Baloo 2, con su licencia OFL, y la versión o el commit de origen);
- cómo se cargan en JavaFX;
- de dónde salen los trazos de los íconos y con qué licencia;
- qué se reutiliza de la agenda de P6 para el panel derecho;
- los choques con el diseño o con la especificación.

## Alcance

1. **Estilo (§2 del diseño):**
   - tokens de color, tipografía, forma y espacio;
   - se quitan las tarjetas blancas y las sombras, salvo la del botón principal;
   - se quita el arreglo de DejaVu para Linux si las fuentes estáticas lo hacen innecesario.
2. **Estructura (§3):** menú sobre marfil con íconos, la marca y los dos grupos de entradas; encabezado; contenedor principal.
3. **Pantallas (§4):**
   - Inicio, con la tabla «Agenda de hoy», las cuatro tarjetas indicadoras, «Últimos pacientes» y la franja de avisos;
   - Pacientes, con los totales, Activos/Archivados en el menú, páginas numeradas, Edad, Última consulta y «+ Agendar cita»;
   - Agenda, con los botones de píldora, el panel derecho (minicalendario, «Ver esta semana», «Citas de hoy»), la columna de hoy, la línea de la hora actual y la búsqueda de citas por paciente;
   - pantallas derivadas y diálogos según §4.4.
4. **Componentes e interacción (§5 y §6):**
   - ventanas emergentes que se cierran con Esc o un clic fuera, según la regla;
   - foco de teclado visible en todos los controles;
   - fundido de 120 ms que respeta la preferencia de reducir el movimiento.
5. **Correcciones de la prueba manual de P6:**
   1. La fecha escrita a mano en el `DatePicker` se confirma al validar, con su prueba.
   2. El error nombra solo los campos que faltan y los resalta.
   3. Todas las fechas en `dd/MM/yyyy`, con la guía «dd/mm/aaaa».
   4. «La contraseña sirve.» pasa a «La contraseña cumple los requisitos.».
   5. Bloque de cita con hora y nombre en una línea, y «…» si no cabe.
   6. Durante la espera por intentos fallidos: solo el mensaje de espera, cuenta atrás en vivo y Entrar desactivado. Lo mismo en «Recuperar el acceso».
   7. Columna de hoy y línea de la hora actual (también en el punto 3).

## Fuera de alcance

Funciones nuevas fuera de las pantallas de P6 · notas, antecedentes y documentos (P7) · Perfil y Configuración (P8) · dependencias nuevas, salvo los archivos de fuente y los trazos de íconos, que son recursos y no bibliotecas.

## Criterios de aceptación

| ID | Criterio | Método |
|---|---|---|
| P6b-01 | Nunito y Baloo 2 se cargan desde los recursos en Windows y en Linux; la negrita se ve en ambos; la licencia OFL va incluida | T + I |
| P6b-02 | Una prueba calcula el contraste de todos los pares de texto y fondo del CSS y exige al menos 4.5:1; el borde de los campos, al menos 3:1 | T |
| P6b-03 | Capturas de Inicio, Pacientes y Agenda junto a las del diseño oficial en el informe; diferencias restantes listadas y justificadas | I |
| P6b-04 | Inicio muestra las cuatro tarjetas con datos correctos; «Próxima cita» y «Citas pendientes» cuentan solo lo de hoy | T |
| P6b-05 | Pacientes: totales correctos, páginas numeradas estables y «+ Agendar cita» abre Agendar con el paciente elegido | T |
| P6b-06 | Agenda: el minicalendario lleva a la semana o al día; la búsqueda lleva a la cita y la resalta; la columna de hoy y la línea de la hora actual aparecen solo en la semana en curso | T |
| P6b-07 | Ventanas emergentes: Esc y un clic fuera cierran avisos y el detalle; un formulario con cambios pregunta antes; las confirmaciones solo se cierran con «Volver» | T |
| P6b-08 | Las correcciones 1 a 6 tienen su prueba o su captura | T + I |
| P6b-09 | Capturas a 1280×832 y a 1280×672 (1920×1080 al 150 %) sin cortes | I |
| P6b-10 | Siguen pasando todas las pruebas de P6 (hilo, bloqueo, logs sin datos) | T |
| P6b-11 | `windows-test` y `windows-package` en verde | P |
| P6b-12 | Prueba manual del usuario en Windows: recorrido completo, más lo que faltó en P6 (bloqueo a los 10 min, cierre con la X, escala de 150 %) | P |

## Reglas para Claude Code

- Plan primero; código solo después de la aprobación.
- Si algo del diseño choca con una decisión registrada (U-UI-2, D-039), gana la decisión, y se anota.
- Commits pequeños con el script firmado; sin push.
