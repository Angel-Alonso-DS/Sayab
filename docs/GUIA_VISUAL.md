# Sayab — Guía visual preliminar (extraída del diseño oficial)

**Versión:** 0.1
**Fecha:** 13 de diciembre de 2026
**Fuente:** `kanara_diseno_oficial.svg` (autoridad visual, D-003). Los valores se extrajeron del SVG con un script y se verificaron sobre el render.
**Límite:** la tipografía está convertida a trazos, así que **no se puede identificar la fuente**. Hay que preguntar al autor del diseño o elegir una equivalente en la Fase C.

## Paleta

| Token propuesto | Valor | Uso observado | Apariciones en el SVG |
|---|---|---|---|
| `fondo` | `#FFF9EA` | Fondo general (marfil) | 248 |
| `texto` | `#22232A` | Texto de tablas y datos | 105 |
| `primario` | `#243B8F` | Navegación activa, botones principales, títulos, encabezados de tabla | 88 |
| `borde` | `#B6B1AA` | Bordes de tarjetas, campos y tablas; bloques de citas en la agenda semanal | 31 |
| `acento` | `#24718F` | Botón «Semana», página activa, «Ver esta semana», acciones de fila | 8 |
| `texto-secundario` | `#35373F` | Texto auxiliar | 4 |
| `estado-pendiente` | `#A78C2A` | «Pendiente» | 2 |
| `estado-ok` | `#3B8F24` | «Realizada» y también «Cancelada» | 2 |

**Ambigüedad del mockup:** «Realizada» y «Cancelada» comparten el verde. Se recomienda un color distinto para «Cancelada» y para «No se presentó» (que aparece en el color de texto). Esto es una **recomendación** y se registra en DIS-08.

## Forma

- Radios de esquina: 13–14 px en campos, botones y tablas; 23 px en tarjetas de indicadores.
- Bordes de 2 px.
- Botones principales con sombra interior inferior (desplazamiento −2 px) en tono primario.
- Lienzo de diseño: 1280 × 832 por pantalla.

## Composición

- Menú lateral izquierdo con el nombre del producto; arriba Inicio, Pacientes y Agenda; abajo Perfil, Configuración y Cerrar sesión (este último mal rotulado en el mockup).
- Encabezado con el título de la pantalla a la izquierda y el nombre del usuario a la derecha.
- Contenido dentro de un contenedor grande con borde suave; tablas dentro de subcontenedores.
- Al trasladar el diseño a Sayab se sustituye el nombre «Kanara» por «Sayab» (D-001) y no se reutilizan los datos de ejemplo.
