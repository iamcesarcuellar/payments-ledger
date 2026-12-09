# 64. Un solo efecto por respuesta del banco: repetida, demorada, perdida, contradictoria, y la devolución antes del pago

[English](../../adr/0064-each-bank-answer-has-one-effect.md) <!-- source: sha256 bec7331c007e8396 -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

Un banco publica el mismo reporte dos veces, lo publica un día tarde, no lo publica hasta que se le pregunta, dice algo
que contradice lo que dijo antes, nombra una transacción que no es ninguna dispersión de la organización, o devuelve una
dispersión antes de que el libro mayor la haya visto pagada (su reporte se perdió o se demoró). El libro mayor debe
aplicar cada respuesta una sola vez, negarse a aplicar lo que contradice un paso final, dejar constancia de cada
anomalía y nunca descartar una devolución.

## Opciones consideradas

1. Aplicar archivos completos en una sola transacción y confiar solo en la identidad del archivo.
2. Anotar cada archivo tomado, aplicarlo transacción por transacción bajo el bloqueo de la dispersión, anotar lo que
   hizo cada transacción en la misma transacción que su efecto, y dejar en espera una devolución que llega antes de su
   pago.
3. Preguntarle al banco por cada dispersión antes de aplicar nada.

## Decisión

La opción 2 (V013).

- **Por archivo.** Un archivo se guarda una sola vez, por su identificador en el banco; un segundo archivo con un
  mensaje ya aplicado (un reporte repetido) se anota como repetido y no tiene efecto; un archivo que nadie puede leer se
  anota como ilegible.
- **Por transacción**, en una transacción propia, para que ninguna transacción mueva el dinero de dos dispersiones: la
  fila de la dispersión se bloquea y su estado decide. Pagada o rechazada, para una dispersión enviada, la mueve
  (ADR 60); la misma respuesta otra vez es repetida; una respuesta que contradice un paso final (pagada después de
  rechazada, una devolución de una dispersión rechazada) no cambia nada, queda en el registro como un error y se
  cuenta; un identificador que no es ninguna dispersión de la organización se anota como desconocido y se cuenta. Lo
  que hizo cada transacción se escribe en `payouts.bank_answers` con su efecto, con el archivo y la posición como clave,
  así que un archivo que se aplica otra vez después de una caída no hace nada dos veces.
- **La devolución antes del pago.** Una devolución de una dispersión que todavía está enviada se guarda en
  `payouts.waiting_returns`: ni se aplica ni se descarta, y la transacción que anota el pago la aplica justo después,
  en la misma transacción.
- **Lo demorado y lo perdido.** Un reporte demorado simplemente llega más tarde, y las dispersiones siguen en tránsito
  hasta entonces; uno perdido se recupera preguntando por el lote (ADR 62). Una respuesta para una dispersión de un lote
  cuyo acuse de recibo el libro mayor no ha visto se deja para la siguiente pasada.
- **Telemetría.** Las respuestas se cuentan según lo que dijo el banco y lo que hicieron aquí; se miden los reportes
  recuperados, los archivos enviados y sus reintentos, las devoluciones en espera y lo que las dispersiones tienen en
  la 2300 y la 2700.

## Consecuencias

- Repita, demore o pierda el banco sus archivos, cada dispersión se mueve una sola vez por paso, y queda constancia de
  cada anomalía.
- Un archivo se aplica en tantas transacciones cortas como dispersiones tiene, más unas pocas alrededor de ellas.
- Una respuesta contradictoria necesita a una persona: el producto la anota y deja la dispersión como estaba.
