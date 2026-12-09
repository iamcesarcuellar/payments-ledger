# 237. Las ejecuciones largas anotan la velocidad propia del runner

[English](../../adr/0237-the-long-runs-note-the-runners-own-speed.md) <!-- source: sha256 4351634964388bac -->

- Estado: aceptada; modifica [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)
- Fecha: 6 de diciembre de 2026

## Contexto

El trabajo más largo del CI, Full stack, tardó de 13 min 11 s a 16 min 37 s en un cambio y de 15 min 09 s a
17 min 24 s en el siguiente, el mismo commit con 53 s de diferencia en dos runners. Todo lo que se midió en los runners
más lentos fue más lento, lo hubiera tocado el cambio o no, pero nada en el resumen de una ejecución decía qué tan
rápido era su runner: no se podía saber si el código se había vuelto más lento. Los runners de GitHub difieren en sus
procesadores y en lo demás que corre en sus hosts.

## Opciones consideradas

1. Comparar promedios de muchas ejecuciones: un cambio tiene cuatro ejecuciones como mucho.
2. Anotar, en cada ejecución larga, cuánto tarda algo que no depende del código del producto.
3. Un runner propio del proyecto, siempre el mismo: una máquina que hay que pagar y mantener.

## Decisión

La opción 2, dos mediciones, escritas en el resumen que ya guarda cada ejecución larga (el de la pila completa, el del
panel y los de los dos ensayos):

- **Un conteo fijo en el shell**, antes de que corra cualquier otra cosa: en un procesador, y luego en todos los
  procesadores a la vez. El primero es la velocidad del procesador; el segundo, lo que queda cuando todos están
  ocupados, como lo están mientras arranca una pila.
- **El primer arranque de Kafka**, desde el arranque de su contenedor hasta la línea propia de Kafka que dice que el
  servidor arrancó: un servicio de Java de una versión fijada, con parámetros fijados, que arranca como lo hacen los
  servicios del producto. Los registros de las ejecuciones anteriores también lo tienen.

Ninguna de las dos es una comprobación: una medición que no se puede tomar lo dice, y la ejecución sigue. El tiempo de
cada clase de las pruebas del backend también se guarda con cada ejecución del trabajo del núcleo, haya pasado o
fallado (`core-summary`).

## Consecuencias

- Dos ejecuciones se comparan cuando sus runners midieron parecido: una diferencia grande que quede entre ellas es del
  código. Los tiempos de runners distintos no se dividen por sus mediciones, porque no todos los pasos esperan al
  procesador: la construcción de las imágenes también espera descargas, y el caos, pausas que saca su semilla.
- Los runners, en efecto, son distintos. En la primera ejecución que tomó las mediciones (la del CI, el 6 de diciembre
  de 2026), el conteo fijo tardó 1,5 s en tres de los trabajos largos, en un modelo de procesador, y 2,5 s en el
  cuarto, en otro.
- Cada ejecución larga tarda unos segundos más.
- El conteo mide solo los procesadores: un runner con un disco lento o una red lenta se nota en el arranque de Kafka,
  si es que se nota.
