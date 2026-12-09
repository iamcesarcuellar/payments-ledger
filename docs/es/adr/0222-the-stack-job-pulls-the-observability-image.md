# 222. El trabajo de la pila descarga la imagen de observabilidad en vez de guardarla

[English](../../adr/0222-the-stack-job-pulls-the-observability-image.md) <!-- source: sha256 bc951c0670c43685 -->

- Estado: aceptada; modifica [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)
- Fecha: 4 de diciembre de 2026

## Contexto

Cada trabajo del CI guarda las imágenes que fija `compose.yaml` en una caché propia, que se restaura y se carga antes
de que corra su target de make ([ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)). La pila de
pruebas ahora corre el contenedor de observabilidad
([ADR 216](0216-the-observability-configured-from-the-repository-and-in-the-stack-under-test.md)), cuya imagen pesa
2,8 GB. En el trabajo de la pila completa, restaurar la caché con ella tardó 38 s en lugar de 3 s, y cargarla, 37 s en
lugar de 13 s: cerca de un minuto más antes de que `make test-stack` pudiera arrancar, en cada ejecución. La corrida
misma necesita la imagen solo después de las imágenes que construye, que tardan cerca de un minuto: la primera
comprobación que la usa, la de los parámetros de la observabilidad, ya corre al lado de esa construcción.

## Opciones consideradas

1. Guardar la imagen en la caché, como cualquier otra imagen fijada.
2. Dejarla fuera de la caché de la pila completa, y que la corrida la descargue mientras se construyen las imágenes.
3. Cargarla desde la caché en segundo plano, más allá del paso que carga la caché.

## Decisión

La opción 2. `deploy/ci/images.sh` toma los nombres, en el bloque de imágenes fijadas de `compose.yaml`, de las
imágenes que un trabajo deja fuera (`IMAGES_LEAVE_OUT`): ni las escribe ni las carga, y quita sus archivos de la caché
que guarda. El trabajo de la pila completa deja fuera `observability`. La comprobación de los parámetros de la
observabilidad, que arranca al lado de la construcción de las imágenes, descarga la imagen con su primer contenedor; la
pila de pruebas arranca cuando las dos terminan. Los demás trabajos guardan sus imágenes como antes, entre ellos el
del ensayo del despliegue, que carga esta en el nodo del clúster.

La opción 1 gasta el minuto en el camino hacia la corrida. La opción 3 dejaría un proceso corriendo de un paso al
siguiente.

## Consecuencias

- El trabajo de la pila completa le pide al registry una imagen más en cada ejecución, fijada por su tag, mientras se
  construyen las imágenes; un registry que no responde hace fallar la comprobación de los parámetros de la
  observabilidad, que lo nombra.
- La primera ejecución después de este cambio todavía restaura una caché escrita antes de él, con el archivo de la
  imagen, pero no carga nada de ella; la caché que escribe no tiene ningún archivo de la imagen.
