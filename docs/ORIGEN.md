# Origen de los recursos (P6b)

## Fuentes (licencia SIL OFL 1.1, sin nombre reservado)
- Nunito: `ofl/nunito/Nunito[wght].ttf` de google/fonts (rama main, 01-ene-2027); fuente original de googlefonts/nunito, commit 8c6a9bb9732545b9ed53f29ec5e1ab0ff53c4e6f.
- Baloo 2: `ofl/baloo2/Baloo2[wght].ttf` de google/fonts (rama main, 01-ene-2027); fuente original de yanone/Baloo2-Variable, commit da523dfa21aa0e376253d61c21e39146dc55702a.
- Los archivos estáticos se generaron a partir de los variables con fontTools 4.67.0 (`varLib.instancer`, `updateFontNames=True`), porque JavaFX no dibuja la negrita con fuentes variables. La OFL permite versiones modificadas y estas fuentes no tienen nombre reservado.
- Pesos: Nunito 700 (Bold) y 800 (ExtraBold); Baloo 2 400 (Regular), 500 (Medium) y 700 (Bold).
- Nombres internos: «Nunito» Bold; «Nunito ExtraBold» Regular; «Baloo 2» Regular y Bold; «Baloo 2 Medium» Regular.

## Íconos (licencia Apache 2.0)
- Material Symbols Rounded, relleno (fill 1), 24 px, de google/material-design-icons (rama master, `symbols/web/<nombre>/materialsymbolsrounded/<nombre>_fill1_24px.svg`, 01-ene-2027).
- home, group, calendar_clock, account_circle, settings, logout, block.
- El viewBox es `0 -960 960 960`: al pasar el trazo a `SVGPath` hay que escalarlo y trasladarlo.
