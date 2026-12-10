# 97. Las diferencias que el simulador pone a propósito en un archivo, elegidas solo por los datos

[English](../../adr/0097-differences-the-simulator-puts-on-purpose.md) <!-- source: sha256 acfa378bed9bbfe1 -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

Hay que mostrar que la conciliación encuentra cada diferencia que puede traer un archivo del riel.
El simulador debe ponerlas a voluntad, con un clic, siempre de la misma forma para los mismos datos, y llevar una
lista de lo que puso para compararla con lo que encontró la conciliación; el archivo debe seguir cuadrando por sí
solo, o el libro mayor lo rechazaría en vez de conciliarlo.

## Opciones consideradas

1. Fallas simuladas al azar, con porcentajes.
2. Una cantidad de cada tipo, pedida para el próximo archivo de un participante, aplicada con reglas fijas, y cada
   diferencia registrada.

## Decisión

Opción 2, en la API y el panel del simulador, para el próximo archivo de un participante:
una cantidad de cada uno de cinco tipos.

- **omitida**: una transferencia liquidada no aparece en ese archivo ni en ninguno posterior.
- **fantasma**: aparece una transferencia que el participante nunca recibió: COP 10.000 más COP 1.000 por cada
  fantasma anterior a ella en el archivo, con un identificador de transacción derivado del participante,
  la fecha y su lugar.
- **alterada**: una línea trae un monto distinto del liquidado: una décima parte más para la primera, tercera, ...
  línea alterada, una décima parte menos para la segunda, cuarta, ... (al menos un centavo; más cuando restar no
  dejaría nada).
- **duplicada**: una línea aparece dos veces, con la copia justo después.
- **tardía**: una transferencia liquidada no aparece en el archivo de su día y aparece en el siguiente,
  con su fecha de liquidación original.

La regla de elección: las liquidaciones del archivo, en orden ascendente de su referencia (el identificador de
transacción del riel, o el identificador que el participante le dio a una devolución); los tipos se atienden en el
orden omitida, tardía (solo transferencias), alterada, duplicada (cualquier línea), y cada uno toma las primeras
líneas que todavía no se han tomado; ninguna línea toma dos. Lo que no encuentra una línea libre no se aplica,
y se anota así. El archivo sigue cuadrando consigo mismo: sus sumas y su saldo final
son los de las líneas que trae, y el archivo siguiente abre en ese saldo final. Cada diferencia puesta se guarda
(archivo, tipo, referencia, lo que se liquidó y lo que dice el archivo),
y la API y el panel del simulador la listan.

El buzón tiene una falla simulada, apagada, para el próximo cierre o encendida: un archivo repetido, publicado dos
veces como dos entradas del buzón con el mismo mensaje y el mismo contenido.

## Consecuencias

- La comprobación compara la lista del simulador con las diferencias de la conciliación, una por una.
- Lo que cuesta: la elección favorece las primeras líneas de un día, y un día con pocas líneas
  puede no alcanzar para todos los tipos pedidos.
- Estos tipos son de este simulador, no una descripción de cómo falla ningún riel real.
