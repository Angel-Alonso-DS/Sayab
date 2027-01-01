# P6 — Interfaz base, acceso y agenda: informe

Rama `hito/p6-interfaz-base`. Plan aprobado en D-039. **Estado: implementado y con pruebas en verde en Linux. Faltan la ejecución en Windows (CI) y las pruebas manuales.**

## 1. Qué hay

- Aplicación JavaFX (`app.sayab.Launcher`): primer arranque (desde cero o restaurando), inicio de sesión y recuperación, carpeta de respaldo, bloqueo, cierre con respaldo, Inicio, Pacientes (lista, alta, resumen con archivar/desarchivar) y Agenda propia (semana y día, agendar, detalle).
- Un solo hilo para la base y el disco (`Worker`). `ThreadGuard` lanza si una entrada de las capas se llama desde el hilo de interfaz.
- Cambios en capas anteriores: guarda de hilo; `Patients.possibleDuplicates`; `Access.passwordProblem`; `Backups.Result.missingOrDamaged`; carpetas propias del prototipo.
- Dependencias: `javafx-base`, `javafx-graphics`, `javafx-controls` 27.0.1.1; `atlantafx-base` 3.0.0; `javafx-swing` 27.0.1.1 solo en pruebas.
- `.github/workflows/windows-package.yml`: app-image y MSI de «Sayab (prototipo)», sin firma.

## 2. Cambios de D-039

| Cambio | Cómo quedó |
|---|---|
| Ventana mínima 1200×640; formularios y ficha desplazables; aviso solo por debajo, según el área útil | `WindowFit`, sobre `Screen.getVisualBounds()`. Capturas a 1280×672 en `capturas-p6/`. |
| Prototipo separado | `-Pprototype=true`: raíz `Sayab-Prototipo` (Linux `sayab-prototipo`), título «Sayab (prototipo)» y franja «Prototipo: no capture pacientes reales». Sin la propiedad se compila la versión normal. |
| «Terminando el respaldo…» | En el bloqueo, si el desbloqueo espera al respaldo. |

**Ajustes posteriores**

- D-040: RQ-32, RQ-33, RQ-35, RQ-36 y RQ-41 quedan en la lista de aprobados de `CLAUDE.md` y de la especificación.
- La ficha de un paciente con «datos incompletos» tiene «Completar datos»: abre el formulario de alta con lo ya guardado y llama a `Patients.complete` (RQ-02). El aviso de duplicado excluye al propio paciente.

## 3. Criterios

«Cumplido (T)» se refiere a Linux. Las partes P quedan pendientes (§6).

| Criterio | Estado | Evidencia |
|---|---|---|
| P6-01 | Cumplido (T) | `AccessCycleTest.p601*` |
| P6-02 | T cumplida; P pendiente | `p602*` |
| P6-03 | T cumplida; P pendiente | `p603*` (contraseña y código) |
| P6-04 | T cumplida; P pendiente | `p604*` |
| P6-05 | T cumplida; P pendiente | `p605*`, `WindowTest.p605*` |
| P6-06 | T cumplida; P pendiente | `p606*`. El guardado de borrador se prueba con un objeto simulado: no hay editor de notas hasta P7. |
| P6-07 | Cumplido (T), con el límite de §7 | `p607*`, `WindowTest.p607AndP614*` |
| P6-08 | T cumplida; I pendiente | `ScreenModelsTest.p608*` |
| P6-09 | T cumplida; P pendiente | `p609*`, incluido completar los datos de un paciente incompleto |
| P6-10 | Cumplido (T) | `AgendaLayoutTest`, `ScreenModelsTest.p610*`, `WindowTest.p610*` |
| P6-11 | T cumplida; P pendiente | `p611*` |
| P6-12 | T cumplida; I pendiente | `StyleTest.p612*` (contraste ≥ 4.5:1 y tachado) |
| P6-13 | T cumplida; P pendiente | `StyleTest.p613*`, `WindowTest.p613*` |
| P6-14 | Cumplido (T), para el recorrido de la prueba | `WindowTest.p607AndP614*`: registro y avisos sin contraseñas, código, nombres ni teléfonos. No recorre restauración ni recuperación con la ventana. |
| P6-15 | **Pendiente** | Requiere push; los flujos no se han ejecutado en Windows. |
| P6-16 | **Pendiente** | Lista en §6. |
| P6-17 | Cumplido (I) | Este informe y `capturas-p6/` |

## 4. Evidencias

```
nix develop -c ./gradlew clean check                        BUILD SUCCESSFUL · 228 pruebas, 0 fallas, 0 omitidas
nix develop -c ./gradlew clean check jpackageInput -Pprototype=true     BUILD SUCCESSFUL
nix develop -c ./gradlew screenshots                        BUILD SUCCESSFUL · 39 capturas
```

Además, en Linux: `jpackage --type app-image` con los módulos del flujo y arranque de 15 s sin pantalla y con datos temporales; creó `logs/sayab.log` y `sayab.lock`, sin errores. No sustituye a la prueba en Windows.

**Supuestos verificados**

- JavaFX 27.0.1.1 y AtlantaFX 3.0.0 compilan y corren con Java 25.
- JavaFX trae una plataforma sin pantalla (`-Dglass.platform=Headless`); las pruebas de ventana y las capturas no necesitan monitor. En Windows está por verificar.

**Defecto encontrado y corregido:** los desplegables de sexo y tipo de sangre usaban una lista inmutable y el formulario de paciente fallaba al dibujarse. Lo detectó `WindowTest`.

## 5. Capturas

`docs/hitos/capturas-p6/`, con datos ficticios, a 1280×832 y 1280×672: primer arranque, restaurar, datos de la médica, código, carpeta, Inicio, Pacientes, alta, resumen, resumen con datos incompletos, completar datos, agenda (semana y día), detalle, agendar, bloqueo, cierre con problema, inicio de sesión, recuperación; y `00-prototipo` con la franja. Se generan en Linux (DejaVu Sans); en Windows la fuente es la del sistema.

## 6. Pruebas manuales en Windows 11 (P6-16)

Con el artefacto `sayab-prototipo-installer` (o `sayab-prototipo-app-image`) de `windows-package`. **Solo datos ficticios.** Al no estar firmado, Windows puede advertir al instalar.

1. Instale y abra «Sayab (prototipo)». Debe verse la franja roja.
2. Ábralo una segunda vez: debe decir «Sayab ya está abierto en esta computadora.»
3. «Empezar desde cero»: nombre y cédula ficticios; pruebe una contraseña corta (debe explicarlo) y luego una válida.
4. Anote el código. Escriba mal un grupo (no avanza) y luego bien.
5. Carpeta de respaldo: anote si propone una dentro de OneDrive. Úsela.
6. Pacientes → Registrar: uno completo y uno con solo nombre y teléfono. Repita nombre y teléfono: debe advertir antes de guardar. En el incompleto, «Completar datos»: el formulario trae nombre y teléfono; al guardar completo deja de decir «Datos incompletos».
7. Busque sin acentos un nombre con acento. Archive un paciente con cita, véalo en «Archivados» y desarchívelo.
8. Agenda: clic en un hueco (hora redondeada a 10 min), agende; intente otra encimada (debe rechazarla); reprograme, cancele, marque «No se presentó» y «Realizada». Arrastrar no debe mover nada. Revise Semana y Día.
9. Deje un alta a medias y espere 10 minutos: debe quedar solo el bloqueo; al desbloquear sigue lo escrito. Repita suspendiendo el equipo más de 10 minutos.
10. Con el alta a medias, cierre la ventana: debe preguntar «Descartar y cerrar» / «Volver».
11. Cierre: debe aparecer «Haciendo el respaldo…». Compruebe el `.sayabbak` en la carpeta.
12. Cambie el nombre de la carpeta de respaldo, abra e inicie sesión: debe pedir carpeta.
13. Falle la contraseña varias veces: mensaje genérico y espera con cuenta regresiva. Entre con el código y vea el aviso.
14. En otra cuenta de Windows, o tras borrar `%LOCALAPPDATA%\Sayab-Prototipo`, restaure el respaldo con la contraseña.
15. Escala 150 % en 1920×1080: la ventana cabe y los formularios se desplazan. Con una escala que deje menos de 1200×640, debe avisar.

## 7. Límites y consecuencias

- Con un solo hilo, desbloquear puede esperar al respaldo del primer bloqueo del día.
- El progreso del respaldo es indeterminado.
- Restaurar con el código obliga a fijar una contraseña nueva.
- Si Windows se apaga con Sayab abierto, puede no haber respaldo al cerrar.
- El prototipo va sin firma (firma e instalador con asistente: P9).
- La guarda de hilo cubre las entradas de las capas; no detecta un acceso directo a archivos escrito en la interfaz.
- El teclado y el ratón dentro de un calendario o lista desplegada no reinician la cuenta de 10 minutos.
- RQ-03 (editar datos, P-07) pasa a P7. Un paciente con «datos incompletos» sí se completa desde su ficha (RQ-02).
- Como Perfil llega en P8, tras recuperar el acceso solo se avisa de que conviene generar un código nuevo.
