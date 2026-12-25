# Sayab — Recomendación de stack

**Versión:** 0.3
**Fecha:** 22 de diciembre de 2026 (22:21)
**Cambio respecto a v0.2:** el usuario **descartó Electron** y precisó sus preferencias (D-017). Se basa en `COMPARACION_TECNOLOGIAS_v2.md`, verificada en parte por el orquestador. La v0.2 se conserva en `historico/`.
**Estado:** **Recomendado (orquestador). No es una decisión:** la elección es del usuario (U-C).

## 1. Qué cambia

- **La memoria RAM no distingue a las opciones en Windows.** Un issue de Tauri midió en Windows 10 399 MB (Tauri) frente a 318 MB (Electron) en postman.com, y 370 MB frente a 312 MB en vscode.dev, porque Tauri usa WebView2, basado en Chromium. JavaFX ronda los 100–250 MB según un reporte de 2023 (una sola medición). La ventaja real de las opciones con WebView2 es el **tamaño del instalador**, no la RAM.
- Por tanto, lo que decide la elección es la **estructura simple**, el **lenguaje del código crítico** (Java o TS) y el **cifrado de SQLite**.

## 2. Recomendación: camino en tres pasos, con salida temprana

| Paso | Stack | Cuándo | Por qué | Costo |
|---|---|---|---|---|
| **1** | **JavaFX 27 + AtlantaFX 3 + CalendarFX**, Java 25, **un solo módulo** de Gradle (como Ocao), `sqlite-jdbc` cifrado de Willena, PDFBox para mostrar PDF | Primero: prueba de concepto de 3 a 5 días | Una herramienta, un lenguaje (el backend actual del usuario), un módulo. Cifrado de SQLite maduro en una sola dependencia. El esquema Kanara v2 se usa tal cual por JDBC | Riesgo estético y de productividad de la IA al hacer UI en JavaFX |
| **2** | **Tauri 2 + React/TS** (interfaz) + **sidecar Java 25** ligero (Javalin o el servidor HTTP del JDK) para lo crítico | Solo si el paso 1 no pasa el criterio visual | Interfaz web moderna, con lo crítico en Java revisable y sin escribir Rust | Tres cadenas de herramientas (npm, cargo, Gradle): justo lo que no le gustó de Kotlin. Instalador más grande (JRE incluido) |
| 3 | Tauri 2 + React/TS + Rust acotado (~200–400 líneas, rusqlite con SQLCipher) | Solo si quiere TS sin Java | La opción más ligera en disco | El código crítico queda en Rust, que no puede revisar |

**Descartados:** Electron (D-017); Electrobun (`bun:sqlite` no carga SQLCipher en Windows, y el autor no se compromete a revisar issues); Neutralino (el patrón del paso 2 con una base menos madura); JavaFX WebView con React (motor web atrasado); bindings de webview para Java (inmaduros); Compose y Flutter (preferencias del usuario).

## 3. Prueba de concepto del paso 1: alcance y criterios

**Alcance**, en el repositorio `Sayab`, rama `poc-javafx` y sin push del agente:
1. Agenda semanal y diaria con CalendarFX, y la ficha de un paciente, con el tema marfil y azul oscuro de la guía visual.
2. Base SQLite cifrada con contraseña, con el esquema Kanara v2 y los triggers de inmutabilidad funcionando.
3. Visor de un PDF.
4. Respaldo cifrado y restauración en otra carpeta.
5. Instalador de Windows generado en GitHub Actions (jpackage), y `flake.nix` que ejecute la app en NixOS.

**Criterios para pasar** (los aplica el usuario y la medición se hace en Windows 11):

| # | Criterio | Cómo se verifica |
|---|---|---|
| 1 | El aspecto se parece a los mockups oficiales | Comparación visual del usuario |
| 2 | La IA generó la interfaz sin pelear con el CSS de JavaFX | Bitácora de la prueba: cuántas iteraciones hicieron falta |
| 3 | La RAM y el instalador son aceptables para el usuario | Suma de todos los procesos en el Administrador de tareas; tamaño del `.msi` o `.exe` |
| 4 | El cifrado, los triggers, el respaldo y la restauración funcionan | Pruebas automatizadas en verde |
| 5 | La app corre en NixOS | `nix run` |

Si no se cumple el criterio 1 o el 2, se pasa al paso 2. Si falla el 4, se reevalúa el cifrado antes de cambiar de stack.

## Fuentes

- [Tauri, issue #5889 (consumo de memoria)](https://github.com/tauri-apps/tauri/issues/5889)
- [AtlantaFX](https://github.com/mkpaz/atlantafx) · [sqlite-jdbc con cifrado (Maven Central)](https://central.sonatype.com/artifact/io.github.willena/sqlite-jdbc)
- Resto de fuentes en `COMPARACION_TECNOLOGIAS_v2.md` (87 referencias con URL).
