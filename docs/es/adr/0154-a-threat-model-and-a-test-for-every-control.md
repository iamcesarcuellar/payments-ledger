# 154. Un modelo de amenazas en el repositorio, y una prueba para cada control

[English](../../adr/0154-a-threat-model-and-a-test-for-every-control.md) <!-- source: sha256 c583b83dae00012f -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

La seguridad se cuidaba funcionalidad por funcionalidad: cada módulo comprobaba sus propios permisos, firmas y límites.
Con el repositorio público, quien lo lee necesita ver el todo: qué se protege, de quién, por qué puertas y qué control
responde a cada amenaza. Un control que ninguna prueba ejercita se puede quitar o romper sin que nadie lo note, y un
documento que lista controles sin pruebas afirma más de lo que muestra.

## Opciones consideradas

1. Describir los controles en la documentación de cada módulo.
2. Un solo modelo de amenazas en `docs/security`, por frontera: las amenazas, el control, la prueba que lo cubre y lo
   que no se cubre; cada control listado tiene una prueba que falla cuando se quita el control.

## Decisión

Opción 2. El modelo vive en [docs/security/threat-model.md](../security/threat-model.md) y se actualiza con el código
que cambia un control. Un control se lista solo con la prueba que lo cubre. Antes de listar un control, se quita
una vez a mano y se ve fallar la prueba; un control que ninguna prueba detecta recibe primero una prueba. Lo que no se
cubre se lista con el mismo peso, y también lo que debe agregar quien opere el producto de verdad. Un hallazgo que
sigue abierto se describe en el modelo solo en términos generales.

## Consecuencias

- El modelo afirma solo lo que muestra una prueba.
- Cambiar un control significa cambiar su línea en el modelo, su prueba, o las dos.
- El modelo es una descripción de este repositorio, no una certificación ni una declaración de conformidad con ninguna
  norma.
