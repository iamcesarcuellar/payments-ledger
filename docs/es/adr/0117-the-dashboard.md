# 117. El tablero: tres lecturas, cada cifra del libro mayor o de su proyección, días en la zona horaria de los cortes

[English](../../adr/0117-the-dashboard.md) <!-- source: sha256 556659c3fefe2f25 -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

La primera página del panel era un texto de bienvenida. Pasa a ser el tablero de la organización: dónde está su
dinero, si los libros cuadran, qué pasó hace poco y qué pide atención. Sus cifras deben ser las que muestran las
pantallas a las que llevan, de la misma fuente y del mismo momento; debe cruzar módulos sin que ninguno lea
el esquema de otro; y no debe necesitar decenas de solicitudes.

## Opciones consideradas

1. Armar la página en el navegador a partir de las listas y los reportes que ya existen.
2. Una sola lectura que lo responda todo.
3. Tres lecturas hechas para esta página, cada una donde viven sus datos, con un solo permiso, `dashboard.view`.

## Decisión

La opción 3.

- `GET /api/v1/balance` (módulo ledger): el saldo de cada cuenta auxiliar, el materializado con los deltas aún
  pendientes, que es el saldo que muestran cada cuenta y cada cuenta agrupadora y con el que
  el balance de prueba de un periodo que llega hasta ahora compara sus saldos finales, leído en una sola
  instantánea REPEATABLE READ junto con el plan de cuentas. Por moneda, sin sumar nunca COP y USD. La posición
  sale de las funciones de sistema del plan, nunca de los códigos: la cuenta de compensación del riel y la del
  banco de dispersiones; las cuentas agrupadoras de las billeteras de los clientes y de los comercios (saldo,
  reservado, disponible); las dispersiones en tránsito;
  el IVA y las retenciones por pagar; los pagos entrantes y las dispersiones por devolver; los fondos del riel por
  identificar; y las clases patrimonio, ingresos y gastos. La ecuación contable compara los activos con los pasivos
  más el patrimonio más los ingresos menos los gastos, a partir de los mismos saldos, y muestra los dos lados; una
  que no se cumpla se muestra como un defecto. El indicador de fondos de los clientes es el del ADR 122.
- `GET /api/v1/movements/activity` (módulo ledger, a partir de la proyección de movimientos, que va atrasada por
  diseño): hoy, los últimos siete y los últimos treinta días (cada uno contando hoy), y una serie por hora de las
  últimas 24 horas y por día de los últimos 30 días que no empieza antes del primer movimiento de la organización,
  así que no se inventa ningún día. Los días son los de la zona horaria que el producto ya usa para sus cortes
  (`ledger.payouts.cutoff-zone`, America/Bogota), y la respuesta la nombra. Las cifras, por moneda, cada una con
  cuántas operaciones y cuánto: los pagos recibidos (en bruto: lo que trajo el riel, no los cargos que pagó la
  billetera en el mismo asiento), las devoluciones y los reembolsos (lo que salió por el riel; la captura de una
  reserva se distingue por el origen de su reserva), las dispersiones solicitadas y pagadas, las comisiones
  cobradas (cuántas, y lo que cobraron) y, aparte, lo que las devoluciones deshicieron de ellas, y el resultado del
  periodo, ingresos menos gastos del plan de cuentas de ejemplo. Dice qué tan atrasada va la proyección (el atraso
  del consumidor, las líneas que todavía no muestra, hasta cuándo muestra cada línea).
- `GET /api/v1/attention` (el servicio de la API, que reúne la interfaz pública de cada módulo): las diferencias de
  conciliación abiertas; los ajustes que esperan una decisión y cuántos de ellos puede aprobar quien lee (nunca los
  suyos ni uno que haya propuesto un token suyo); las dispersiones en tránsito durante más de un cierre del banco
  (el libro mayor no ve el cierre del banco simulado; cuenta los cortes del producto: solicitadas antes del
  penúltimo corte); los destinos del webhook desactivados y las entregas fallidas; las invariantes que no se
  cumplen; los asientos que esperan un sello por más de `ledger.seals.late-entry-margin`; los tokens que vencen
  dentro de `ledger.dashboard.tokens-expiring-within`. Cada elemento se lee y se envía solo a quien tiene
  el permiso de su módulo, así que el panel nunca pide lo que el rol no puede ver.

Cada cifra lleva a la pantalla que la muestra: una cuenta o la cuenta agrupadora del plan, el balance de prueba, los
asientos de un tipo en el periodo, los pagos, las listas de cada elemento.

## Consecuencias

- Tres solicitudes dibujan la página; el saldo y la ecuación son exactos en su instante, y la actividad está tan al
  día como dice la proyección.
- Lo que cuesta: en cada lectura, la actividad lee los movimientos de treinta días de la organización y sus líneas
  que le faltan a la proyección (un índice por organización y tiempo ayuda a lo primero); el saldo lee cada cuenta
  de la organización. Las listas enlazadas filtran por días del calendario de quien lee, así que muestran las
  mismas operaciones cuando quien lee está en la zona horaria de los cortes. El tablero es una vista gerencial
  hecha con el plan de cuentas de ejemplo, no un estado financiero, y su resultado del periodo no es una cifra
  tributaria.
