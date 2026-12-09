# 135. De dónde toma la hora el libro mayor

[English](../../adr/0135-where-the-ledger-takes-its-time-from.md) <!-- source: sha256 26aec4782203642d -->

- Estado: aceptada
- Fecha: 28 de noviembre de 2026

## Contexto

Varias reglas comparan instantes: el vencimiento de una reserva (la API rechaza una captura según su reloj, y el worker
da por vencidas las reservas según el suyo), la versión de la tarifa vigente cuando se acredita un pago, la marca de
agua de la conciliación (el reloj del worker menos cinco segundos, frente a instantes que registró la API), los cortes.
Cada servicio toma sus instantes de su propio `Clock`; el simulador, que hace las veces del riel, decide sus plazos con
el reloj de la base de datos.

## Opciones consideradas

1. El reloj de la base de datos para cada decisión.
2. El reloj propio de cada proceso, un `Clock` por proceso, con los relojes de los hosts sincronizados.

## Decisión

Opción 2 para los servicios del libro mayor. Cada regla que decide según la hora toma sus instantes del `Clock` del
proceso, no del `now()` de la base de datos, y lo mismo pasa con los instantes que registran los asientos, las reservas,
los pagos y sus identificadores. Los servicios corren en hosts cuyos relojes se mantienen sincronizados (NTP), y cada
regla que compara instantes de dos servicios admite un desfase pequeño:

- Una reserva se captura o se da por vencida bajo el bloqueo de su fila y según su estado, así que una de las dos gana
  y la otra lo ve; el desfase solo cambia cuál gana cerca del instante, como mucho dentro del desfase, y nunca ganan
  las dos.
- A un pago se le cobra la versión de la tarifa vigente en el instante en que se acredita, leída bajo el bloqueo de
  tarifas de la organización (ADR 49): cerca de un cambio, el desfase puede llevar un pago a la versión de cualquiera de
  los dos lados, nunca a una mezcla de ambas.
- La marca de agua se queda cinco segundos detrás del reloj del worker, mucho más que el desfase de unos hosts
  sincronizados.

El simulador conserva el reloj de la base de datos: hace las veces de una parte por fuera del libro mayor, cuya hora es
la suya.

## Consecuencias

- Las pruebas pueden mover la hora del libro mayor (ADR 129); la de la base de datos no la podían mover.
- Que el libro mayor sea correcto no depende de que los relojes coincidan: lo que se decide bajo un bloqueo se decide
  una sola vez. Lo único que depende de ellos es de qué lado de un instante cae una carrera cercana a él.
