# Sayab — Guía visual preliminar (extraída del diseño oficial)

**Versión:** 0.2
**Fecha:** 1 de enero de 2027
**Fuente:** `kanara_diseno_oficial.svg` (autoridad visual, D-003). Los valores se extrajeron del SVG con un script y se verificaron sobre el render.
**Tipografía:** en el SVG está convertida a trazos; la fuente es dato del usuario (31 de diciembre de 2026). Ver «Tipografía».

## Paleta

| Token propuesto | Valor | Uso observado | Apariciones en el SVG |
|---|---|---|---|
| `fondo` | `#FFF9EA` | Fondo general (marfil) | 248 |
| `texto` | `#22232A` | Texto de tablas y datos | 105 |
| `primario` | `#243B8F` | Navegación activa, botones principales, títulos, encabezados de tabla | 88 |
| `borde` | `#B6B1AA` | Bordes de tarjetas, campos y tablas; bloques de citas en la agenda semanal | 31 |
| `acento` | `#24718F` | Botón «Semana», página activa, «Ver esta semana», acciones de fila | 8 |
| `texto-secundario` | `#35373F` | Texto auxiliar (en la aplicación, `#5A5C66`) | 4 |
| `estado-pendiente` | `#A78C2A` | «Pendiente» | 2 |
| `estado-ok` | `#3B8F24` | «Realizada» y también «Cancelada» | 2 |

### Colores que añade la aplicación

No vienen del SVG. Son los de `docs/DISENO_VISUAL.md` §2 y los de estado, que fija U-UI-2.

| Token | Valor | Uso |
|---|---|---|
| `borde-campo` | `#948F88` | Borde de campos y botones secundarios; contrasta más que `borde` |
| `error` | `#9A1B1E` | Campos con error, sus mensajes y «Cancelar cita» |
| `desactivado` | `#8A8C94` | Entradas desactivadas (contraste 3:1, aceptado) |

### Colores de estado de las citas

| Estado | Texto en listas | Bloque en la agenda (fondo / texto) | Además |
|---|---|---|---|
| Pendiente | `#7A6418` | `#24718F` / `#FFFFFF` | |
| Realizada | `#2E7A1E` | `#2E7A1E` / `#FFFFFF` | |
| Cancelada | `#5A5C66`, tachado | `#E9E4DA` / `#22232A`, tachado | Borde discontinuo; en franja lateral, sin texto y con tooltip |
| No se presentó | `#22232A` | `#B6B1AA` / `#22232A` | Ícono de círculo tachado |

«Realizada» y «Cancelada» compartían el verde en el mockup; U-UI-2 las separa.

## Tipografía

- **Nunito** (700 y 800): títulos y nombre de la marca, en negrita y color `primario`.
- **Baloo 2** (400, 500 y 700): todo lo demás, con dígitos tabulares.
- Tablas, listas y campos a 15 px; menú y botones a 14 px; etiquetas y ayudas a 13 px, que es el mínimo.
- Archivos estáticos con licencia OFL; procedencia en `docs/ORIGEN.md`.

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
