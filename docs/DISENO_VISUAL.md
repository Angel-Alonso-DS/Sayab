# Diseño visual de Sayab (alineación con el diseño oficial)

**Versión:** 0.1 (propuesta para decisión) · **Fecha:** 31-dic-2026
**Autoridad visual:** el diseño oficial de Figma (D-003): las pantallas Inicio, Pacientes y Agenda a 1280×832, exportadas al doble.
**Decisiones que se mantienen:**
- los colores de estado con contraste AA (U-UI-2, D-038);
- la ventana mínima de 1200×640 y las pantallas desplazables (D-039);
- el bloqueo, los formatos y los textos en español (D-038).

**Cambia:** la tipografía. La del sistema (U-UI-3) se sustituye por la del diseño: **Nunito** para los títulos y **Baloo 2** para el cuerpo (dato del usuario, 31-dic-2026).

## 1. Lectura del diseño oficial

- **Qué es:** la herramienta diaria de una médica que trabaja sola. Su trabajo principal es ver **qué sigue hoy** y llegar en dos clics al paciente o a la cita.
- **Tono:** cálido y tranquilo, como papel de consultorio. Fondo marfil, azul institucional y formas suaves de esquinas redondeadas. No hay blancos puros, sombras ni degradados.
- **El elemento memorable es la agenda:** la rejilla con bloques de cita es lo único con color intenso. Todo lo demás (menú, tablas, tarjetas) es sobrio y de línea.
- **La estructura son líneas:** contenedor grande de borde gris, tablas de borde gris con una línea azul bajo el encabezado y filas separadas por líneas grises. La jerarquía la da el **borde y el radio**, no el relleno.

## 2. Tokens

### 2.1 Color

| Token | Valor | Uso | Contraste sobre fondo |
|---|---|---|---|
| `fondo` | `#FFF9EA` | Todo: ventana, menú, contenedores, campos | — |
| `primario` | `#243B8F` | Títulos, menú, encabezados de tabla, botón principal, línea bajo el encabezado | 9.5:1 |
| `acento` | `#24718F` | Botón de vista activa, «Ver esta semana», página actual, acciones secundarias | 5.2:1 |
| `texto` | `#22232A` | Datos de tablas y cuerpo | 14.9:1 |
| `texto-secundario` | `#5A5C66` | Etiquetas de campo, textos de ayuda, placeholder (`#6B6D76`, 4.9:1) | 6.3:1 |
| `borde` | `#B6B1AA` | Contenedores, tablas y separadores (no se usa para texto) | 2.0:1 (decorativo) |
| `borde-campo` | `#948F88` | Borde de campos editables, por el contraste de controles (WCAG 1.4.11; U-VIS-3) | 3.05:1 |
| `error` | `#9A1B1E` | Mensajes de error y la franja del prototipo | 7.8:1 |

**Estados de cita (U-UI-2, sin cambios):**
- Pendiente: `#24718F`, texto blanco.
- Realizada: `#2E7A1E`, texto blanco.
- Cancelada: `#E9E4DA`, borde discontinuo y texto tachado.
- No se presentó: `#B6B1AA`, texto `#22232A` y ícono.
- Etiquetas en tablas: Pendiente `#7A6418` (5.5:1), Realizada `#2E7A1E` (5.1:1), Cancelada `#5A5C66` tachada, No se presentó `#22232A` con ícono.

**Derivados (sin texto encima de bajo contraste):**
- Fila al pasar el ratón: `#F5EDD8`.
- Columna de hoy en la agenda: `#EAF1F0`.
- Línea de la hora actual: `acento`, de 2 px.
- Día elegido en el minicalendario: relleno `primario` con texto `fondo` (el diseño usa gris con texto blanco, que da 2.1:1).

### 2.2 Tipografía

- **Nunito:** títulos y nombre de la marca, en **negrita** y color `primario`.
- **Baloo 2:** todo lo demás.

Ambas tienen licencia OFL y se empaquetan como archivos **estáticos**, porque JavaFX no dibuja la negrita con fuentes variables, como ya se vio en NixOS en P0. Con esto sobra el arreglo de DejaVu de P0 para Linux.

| Rol | Fuente | Peso | Tamaño (px lógicos) | Ejemplo |
|---|---|---|---|---|
| Marca | Nunito | 800 | 28 | «Sayab» en el menú |
| Título de pantalla | Nunito | 700 | 20 | «Agenda», nombre de la médica |
| Título de tarjeta o diálogo | Nunito | 700 | 18 | «Agendar cita» |
| Título de sección | Baloo 2 | 500 | 16 | «Agenda de hoy», «Citas de hoy» |
| Menú y botones | Baloo 2 | 700 | 14 | «Pacientes», «+ Agendar cita» |
| Cuerpo | Baloo 2 | 400 | 14 | Texto corrido, avisos |
| Tablas, listas y campos | Baloo 2 | 400 | 15 | Nombres, teléfonos, horas |
| Etiquetas de campo y ayuda | Baloo 2 | 400 | 13 | «Fecha de nacimiento» |

- **Interlineado:** 1.35 en el cuerpo.
- **Tamaño mínimo:** 13 px, sin excepciones.
- **Sin mayúsculas sostenidas en etiquetas.** Las fechas mantienen el mes en mayúsculas (`10/AGO/2026`), como en el diseño.

### 2.3 Forma y espacio

- **Radios:**
  - 23 px: contenedor principal, tarjetas indicadoras y diálogos;
  - 14 px: tablas, campos y minicalendario;
  - píldora: botones y la entrada activa del menú.
- **Bordes:** 2 px en todo.
- **Sombra:** solo la del botón principal, interior inferior de −2 px en tono `primario`, como en la guía. En ningún otro lugar.
- **Espaciado:** retícula de 4 px. El contenido del contenedor lleva un margen de 24 px. Las filas de tabla miden 40 px.
- **Íconos:** rellenos, como en el diseño (casa, personas, calendario con reloj, usuario, engrane, salida). Se dibujan con `SVGPath` a partir de Material Symbols (Apache 2.0), sin dependencias nuevas.

## 3. Estructura común

```
┌──────────┬─────────────────────────────────────────────┐
│          │ Título de pantalla        Nombre de la médica│
│          │ ┌─────────────────────────────────────────┐ │
│  Sayab   │ │  contenedor principal (radio 23)        │ │
│          │ │                                         │ │
│ ▣ Inicio │ │                                         │ │
│ ▣ Pacien.│ │                                         │ │
│ ▣ Agenda │ │                                         │ │
│          │ │                                         │ │
│ ▣ Perfil │ │                                         │ │
│ ▣ Config.│ │                                         │ │
│ ▣ Salir  │ └─────────────────────────────────────────┘ │
└──────────┴─────────────────────────────────────────────┘
```

- **Menú:**
  - Mismo fondo marfil que la ventana, **sin panel ni línea divisoria**.
  - La marca va a media altura superior y debajo el grupo Inicio, Pacientes y Agenda. El grupo Perfil, Configuración y «Cerrar sesión» queda separado debajo; el diseño rotula por error «Configuración» en la última entrada.
  - La entrada activa es una píldora `primario` con texto `fondo`.
  - Perfil y Configuración aparecen en `#8A8C94` (3.2:1) con el aviso «Disponible en una próxima versión» al pasar el ratón, sin «(Próximamente)» en el rótulo.
- **Encabezado:** el título a la izquierda y el nombre de la médica a la derecha, los dos en Nunito 700 y color `primario`.
- **Contenedor principal:** borde de 2 px y radio de 23 px. El contenido de todas las pantallas va dentro y se desplaza dentro de él.
- **Franja del prototipo:** se mantiene arriba de todo, en `error`, solo en la versión de prototipo.

## 4. Pantallas

### 4.1 Inicio (P-03)

```
┌ Agenda de hoy ─────────────── [+ Agendar cita] ┐ ┌ Próxima cita ─┐
│ Paciente | Teléfono | Hora | Estado            │ │ 11:00 con …   │
│ ───────────────────────────────────────────    │ ├ Citas pendien.┤
│ filas con el estado en su color                │ │ 2             │
└────────────────────────────────────────────────┘ ├ Citas de hoy ─┤
                                                   │ 4             │
┌ Últimos pacientes ──────────── [+ Nuevo paciente]├ Notas por cer.┤
│ Nombre | Teléfono | Edad | Sexo | Última consulta│ │ 0             │
└────────────────────────────────────────────────┘ └───────────────┘
```

- «Citas pendientes» cuenta las pendientes **de hoy**. «Próxima cita» es la siguiente pendiente de hoy; si no hay, dice «Sin más citas hoy».
- Se añade una cuarta tarjeta, **«Notas por cerrar»** (RQ-11), con el mismo estilo. Al hacer clic abre la lista.
- «Últimos pacientes» son los 5 con actividad más reciente, según su alta o su última cita.
- Los avisos (respaldo atrasado, documentos faltantes) van como una franja dentro del contenedor, arriba, con un botón «Entendido».
- Clic en una fila → ficha del paciente o detalle de la cita.

### 4.2 Pacientes (P-04)

```
Total: 12 | Activos: 11 | Archivados: 1                  [+ Nuevo paciente]
[ Buscar por nombre o teléfono…               ] [Activos ▾]  ◂ 1 2 3… ▸
┌ Nombre | Edad | Última consulta | Acción ───────────────┐
│ Martínez Gómez, Pamela | 20 | — | + Agendar cita        │
│ Alondra  (Datos incompletos) | — | — | + Agendar cita   │
└─────────────────────────────────────────────────────────┘
```

- El menú «Filtro» del diseño se usa para **Activos / Archivados** (RQ-04). No hay otros filtros (F2-P9).
- Páginas numeradas, como en el diseño; la actual en `acento` con texto blanco.
- «Última consulta» muestra «—» hasta P7. «+ Nueva consulta» aparece en P7.
- Un paciente incompleto lleva «Datos incompletos» junto al nombre, en `texto-secundario`.
- Clic en la fila → ficha. «+ Agendar cita» abre Agendar con ese paciente ya elegido.

### 4.3 Agenda (P-16)

```
[ Buscar la cita de un paciente…          ]      ◂ Diciembre 2026 ▸
(Semana) ( Día )   ◂ 28/DIC – 03/ENE ▸  [Hoy] [+ Agendar cita]  ┌ minicalendario ┐
┌ Hora | Lu 28 | Ma 29 | … | Do 3 ─────────┐                    └────────────────┘
│ rejilla con la columna de hoy tenuemente  │                    [ Ver esta semana ]
│ resaltada y la línea de la hora actual    │                    Citas de hoy
└───────────────────────────────────────────┘                    12:00 Alice Tapia …
```

- **Semana y Día** como botones de píldora: el activo en `acento` relleno y el otro solo con borde.
- El rango de fechas va entre flechas, como en el diseño. «Hoy» se mantiene como botón secundario.
- **Panel derecho** (como en el diseño y en P0): minicalendario con navegación de mes, «Ver esta semana» y «Citas de hoy». Al hacer clic en un día, la rejilla va a esa semana o a ese día.
- **Bloques de cita** con los colores de U-UI-2. La hora y el nombre van en una línea, con «…» si no caben.
- **Búsqueda (U-VIS-1):** muestra las citas pendientes del paciente buscado. Al elegir una, la agenda va a esa semana y resalta la cita.
- El menú «Filtro» del diseño se quita, porque no hay filtros (F2-P9).
- **Ancho:** a 1200 px de ventana el panel derecho se reduce a 260 px; por debajo de eso, pasa debajo de la rejilla.

### 4.4 Pantallas sin diseño oficial (derivadas)

- **Acceso, primer arranque y bloqueo:** una tarjeta centrada de radio 23 sobre marfil, con la marca Sayab en Nunito 800 arriba. Campos y botones como en §5.
- **Registrar y completar paciente:** dentro del contenedor, en dos columnas con etiquetas encima. Los obligatorios llevan la marca «(obligatorio)» en la etiqueta, no un asterisco.
- **Ficha (P-08):** datos en dos columnas de etiqueta y valor. Secciones «Citas pendientes» y «Notas por cerrar» como tablas del diseño. Acciones como botones de píldora.
- **Diálogos** (Agendar, Detalle, confirmaciones): tarjeta de radio 23, con título en Nunito 700 de 18 px y fondo de la ventana oscurecido al 45 %. La acción principal a la derecha; en las confirmaciones de algo irreversible, la acción segura («Volver») es la destacada.

## 5. Componentes

| Componente | Especificación |
|---|---|
| Botón principal | Píldora `primario`, texto `fondo` en Baloo 700 de 14 px, sombra interior inferior, prefijo «+» solo cuando crea algo |
| Botón secundario | Píldora con borde de 2 px `borde-campo`, texto `primario` |
| Botón de vista activa | Píldora `acento` rellena, texto blanco |
| Campo | Fondo `fondo`, borde de 2 px `borde-campo`, radio 14; con el foco, borde `primario`; con error, borde `error` y mensaje debajo en `error` |
| Fecha | Campo con la guía «dd/mm/aaaa» y botón de calendario; el texto se confirma al validar (hallazgo 1 de P6) |
| Tabla | Contenedor de radio 14 y borde de 2 px; encabezado en Baloo 400 `primario` con línea de 2 px `primario` debajo; filas de 40 px separadas por líneas `borde`; fila al pasar el ratón `#F5EDD8` |
| Tarjeta indicadora | Radio 23, borde de 2 px, etiqueta en Baloo 16 `texto` y valor debajo, centrados |
| Enlace de acción | Texto en `acento` (o `primario` en la primera acción de la fila) con «+», sin subrayado; subrayado con el foco o al pasar el ratón |
| Foco de teclado | Anillo de 2 px `primario` separado 2 px, visible en todos los controles |

## 6. Interacción

- **Ventanas emergentes:**
  - **Esc** y un **clic fuera** cierran los avisos y el detalle de la cita;
  - si un formulario tiene cambios, primero preguntan «¿Descartar los cambios?»;
  - las confirmaciones solo se cierran con «Volver».
- **Movimiento:** ninguno automático. Los diálogos aparecen con un fundido de 120 ms, lo que tarda en entenderse que algo se abrió. Si el sistema pide reducir el movimiento, aparecen sin fundido.
- **Textos:**
  - verbos que dicen lo que pasa («Agendar», «Guardar paciente», «Cancelar cita»);
  - la misma acción con el mismo nombre en todo el flujo;
  - los errores dicen qué falta y cómo arreglarlo, sin disculpas;
  - los vacíos invitan a actuar («No hay citas hoy. + Agendar cita»).

## 7. Revisión frente al diseño genérico

- **El fondo crema es un rasgo típico de diseño generado**, pero aquí viene del diseño oficial (D-003) y se conserva. El carácter no lo da el color de fondo, sino la **estructura de líneas y radios** del diseño, las fuentes redondeadas y la agenda como único punto de color.
- **Se evitan:**
  - tarjetas blancas con sombra (el prototipo las usaba; se quitan);
  - etiquetas en mayúsculas;
  - separadores «·» en los textos (el detalle de cita pasa de «29/DIC/2026 · 14:40» a «29/DIC/2026, de 14:40 a 15:30»);
  - flechas añadidas a los botones.
- **Lo que se quitó al revisar:** una sombra general en las tarjetas indicadoras, que el diseño no tiene.

## 8. Decisiones del usuario

| ID | Decisión | Recomendación |
|---|---|---|
| U-VIS-1 | Búsqueda en la Agenda (está en el diseño y no tenía función definida) | Buscar un paciente, ver sus citas pendientes e ir a la elegida |
| U-VIS-2 | Contenido de Inicio | Como en §4.1, con la cuarta tarjeta «Notas por cerrar» y los avisos en una franja |
| U-VIS-3 | Borde de los campos un poco más oscuro que el del diseño (`#948F88` en lugar de `#B6B1AA`) | Sí: el borde del diseño da 2.0:1 y un campo tiene que distinguirse (3:1) |
