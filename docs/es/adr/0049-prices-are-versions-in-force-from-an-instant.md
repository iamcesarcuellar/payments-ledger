# 49. Las tarifas son versiones vigentes desde un instante, ordenadas frente a los pagos por el bloqueo de tarifas de la organización

[English](../../adr/0049-prices-are-versions-in-force-from-an-instant.md) <!-- source: sha256 165204d1cb8b8d88 -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

Una organización les cobra a sus comercios sobre los pagos entrantes que reciben: una comisión por riel (con una
excepción por comercio que la reemplaza por completo), el IVA sobre esa comisión, las retenciones en la fuente que
decida aplicar, y un plazo antes de que el dinero de un comercio esté disponible. Cada una de esas tarifas cambia con
el tiempo. Un pago debe pagar lo que estaba vigente en el instante en que se acreditó, un cambio debe aplicarse a los
pagos acreditados después de él, y el historial de cada tarifa debe seguir legible para los extractos, los resúmenes
de retenciones y la conciliación. Los cambios llegan mientras se acreditan pagos: el instante en que empieza una
versión y el instante en que un pago lee las tarifas nunca deben contradecirse, ni siquiera para un pago que lee en
los milisegundos entre la inserción de un cambio y su confirmación.

## Opciones consideradas

1. Una fila por parámetro, que se actualiza en el mismo lugar, con un registro de auditoría al lado.
2. Versiones con una fecha de vigencia que elige quien llama, en el futuro o en el pasado.
3. Versiones que solo se insertan, cada una vigente desde el instante en que se registra, y un bloqueo que ordena los
   cambios frente a los pagos a los que se aplican.

## Decisión

La opción 3, en el esquema `pricing` (migración V010).

- **Versiones.** Una tabla por tarifa: `fee_tariffs` (el valor general de la organización para un riel, o la
  excepción de un comercio cuando nombra la billetera del comercio), `vat_rates`, `withholding_rules` con
  `withholding_rule_versions`, `release_delays` (valor general o excepción) y `withholding_agents`. El identificador
  de una versión es un UUID versión 7 cuya marca de tiempo es el instante en que entra en vigencia (una restricción
  ata los dos); unos triggers rechazan todo UPDATE, DELETE y TRUNCATE. La versión vigente en un instante es la
  última de su serie que no sea posterior a él. Terminar una tarifa o una excepción, o apagar una regla, también es
  una versión (`enabled` en false): una excepción apagada devuelve al comercio al valor general.
- **Nada predefinido.** Una organización nueva no tiene comisión, ni porcentaje de IVA, ni regla de retención, ni
  plazo de liberación. Solo los datos de demostración encienden tarifas, en una organización, con porcentajes de
  ejemplo (ADR 51).
- **Comercios.** Las excepciones se identifican por la billetera del comercio: los pagos llegan a una billetera en
  COP, y un titular tiene una billetera por moneda. Los clientes no pagan nada y no tienen plazo de liberación.
- **Orden.** Un cambio entra en vigencia en el instante siguiente a tomar el bloqueo, y estrictamente después del
  cambio anterior de la organización, así que las versiones quedan ordenadas por instante incluso dentro de un mismo
  milisegundo (un índice único por serie mantiene una versión por instante).
- **El bloqueo de tarifas.** Un bloqueo consultivo a nivel de transacción, cuya clave es la organización (una
  constante y los 32 bits bajos de su identificador, que son aleatorios en un UUID versión 7). Cuando se le aplican
  las tarifas al pago de un comercio, se toma en modo compartido antes de leer cualquier tarifa, y se mantiene hasta
  que su transacción se confirma; un cambio lo toma en modo exclusivo antes de leer o escribir una tarifa. Así, un
  cambio espera a los pagos a los que se les están aplicando las tarifas, los pagos que llegan mientras tanto esperan
  al cambio, y las tarifas que leyó un pago son exactamente las vigentes en el instante en que se registra.
  PostgreSQL pone en fila, por orden de llegada, las solicitudes de bloqueos pesados, así que ningún lado deja sin
  turno al otro; una fila bloqueada `FOR SHARE` por cada pago y `FOR UPDATE` por un cambio permitiría que un flujo
  constante de pagos dejara sin turno al cambio. El pago de un cliente no toma ningún bloqueo: nada de lo que paga
  depende de una tarifa.

## Consecuencias

- «La versión vigente cuando se acreditó el pago» es exacta con concurrencia, y cada tarifa conserva todo su
  historial sin costo.
- Un cambio de tarifas espera unos milisegundos a los pagos en curso de la organización, y ellos a él; los pagos de
  otras organizaciones no se tocan (dos organizaciones cuyas claves coinciden solo esperan los cambios de la otra).
- Cada pago de un comercio toma un bloqueo consultivo compartido: tráfico en el gestor de bloqueos sobre un bloqueo
  por organización, que queda por medir bajo carga.
- Las tarifas no se pueden programar para una fecha futura; eso necesita una decisión propia.
- El instante de una versión y el de un pago vienen de los relojes de los servicios, que deben coincidir, como con las
  reservas.
