# Invariantes

[English](../invariants.md) <!-- source: sha256 ff04fc5cabfb8294 -->

Las invariantes son comprobaciones que el producto hace sobre sus propios datos: reglas que los datos de una
organización deben cumplir en todo momento. Esta página dice qué comprueba cada regla y cómo leer su resultado,
para quien opera el producto o lo revisa. Detectan una inconsistencia; no la evitan (eso lo hacen las
restricciones de la base de datos y la forma en que escribe el camino del dinero) y no la reparan. Que se cumplan
dice que el libro mayor es coherente consigo mismo; si coincide con lo que pasó afuera, lo dice la conciliación. No
son una auditoría, ni un control interno certificado, ni el cumplimiento de ninguna norma. Decisiones:
[ADR 115](adr/0115-invariants.md) y [ADR 121](adr/0121-what-the-invariants-detect.md).

## Cómo leer un resultado

Cada regla tiene un nombre estable y, después de cada evaluación, uno de tres estados (`status` en la API):

- **holds**: la regla se cumple. Sus cifras (`figures` en la API) dicen qué se comparó.
- **fails**: la regla no se cumple. Sus cifras dicen por cuánto, y hasta diez identificadores (`examples` en la
  API: de asientos, cuentas, monedas, sellos, operaciones o eventos, nunca datos de personas) dicen dónde mirar.
  La falla se guarda con el instante en que empezó; cuando una evaluación posterior ve que la regla se cumple, la
  falla se cierra con el instante en que se recuperó, y se conserva.
- **not_evaluable**: la regla no se puede evaluar ahora, y su motivo dice por qué: algo de lo que depende va
  atrasado por diseño (los motivos de la proyección, más abajo), su comprobación no se pudo ejecutar
  (`check_error`), o falta la parte que le toca a un módulo (`part_missing`). No es una falla, y una evaluación
  posterior decide.

Para una regla que nunca se evaluó, la respuesta es `not_evaluated`, sin cifras.

Los montos de las cifras son enteros de la unidad menor de la moneda (centavos de peso para COP, centavos de dólar
para USD). `checkedSince`, cuando una regla lo tiene, es el instante desde el cual comprueba de forma estricta
(solo lo tiene `one-event-per-fact`).

Dónde leerlas: la pantalla Salud del sistema del panel; `GET /api/v1/invariants` (todos los roles, y un token con
`invariants.view`); `POST /api/v1/invariants/evaluations` evalúa ahora (los propietarios y los administradores,
y un token con `invariants.evaluate`); `make invariants` (`ORGANIZATION=<id>` para una sola) evalúa cada
organización de la base de datos y termina con un error cuando una regla no se cumple. El trabajo del worker
evalúa, cada 30 segundos, las organizaciones con actividad desde su última evaluación, y aquellas cuya última
evaluación dejó una regla que no se cumple o que no se puede evaluar ahora, hasta que todas las reglas se cumplen.

## Las reglas

### entries-balance

Cada asiento cuadra en cada una de sus monedas (sus débitos son iguales a sus créditos) y tiene exactamente
las líneas que declara; los débitos del libro mayor son iguales a sus créditos en cada moneda. Cifras: `entries`,
`entriesUnbalanced`, `entriesWithoutTheirLines`, `currenciesUnbalanced`, y los débitos y los créditos de cada
moneda (`COP.debits`, `COP.credits`). Ejemplos: los asientos que no cuadran o que no tienen las líneas que
declaran, y las monedas que no cuadran.

### balances-match-lines

En cada cuenta, el saldo materializado (los totales acumulados que se guardan con la cuenta) más los deltas que
esperan para incorporarse a él es la suma de las líneas de la cuenta. Las cuentas que no pueden quedar en
negativo se actualizan en la transacción de cada asiento; las demás dejan deltas que el worker incorpora después,
y la regla los suma, así que es exacta, se haya hecho la incorporación o no. Cifras: `accounts`,
`accountsDifferent`, y, sobre las cuentas que difieren y del lado de su naturaleza, `materialized`, `pending` y
`lines` (para una sola cuenta, sus propias cifras). Ejemplos: las cuentas.

### held-matches-holds

En cada cuenta, lo reservado es la suma de sus reservas activas. Cifras: `held` y `activeHolds` de la organización,
`activeHoldCount`, `accountsDifferent`, y sobre esas cuentas, `heldOfAccountsDifferent` y
`activeHoldsOfAccountsDifferent`. Ejemplos: las cuentas.

### available-not-negative

Ninguna cuenta que no pueda quedar en negativo (las billeteras, y las cuentas propias de la organización
creadas con esa restricción) tiene un saldo disponible negativo: su saldo del lado de su naturaleza menos lo
reservado. Cifras: `accounts`, `accountsNegative`, `lowestAvailable`. Ejemplos: las cuentas.

### one-event-per-fact

Cada hecho tiene exactamente un evento en la bandeja de salida: cada línea de un asiento (`movement.recorded`),
cada paso de una reserva (creada, y capturada, liberada o vencida), cada paso de un pago (aceptado o rechazado;
completado o sin aplicar; fallido; devuelto), de una devolución y de un reembolso (solicitados; completados o
rechazados), cada paso de una dispersión (solicitada, cancelada, incluida en un lote, enviada, pagada, rechazada,
devuelta), cada hecho de la conciliación (un archivo de liquidación recibido, rechazado o conciliado; una
diferencia abierta y cerrada; un ajuste propuesto, aprobado, rechazado o retirado), y cada sello. Cada módulo
comprueba sus propios hechos. Los eventos publicados se borran de la bandeja de salida después de su tiempo de
conservación (una semana), así que de un hecho más antiguo que ese tiempo menos un margen solo se buscan copias
(`checkedSince`); y la bandeja de salida empezó después de que habían ocurrido algunas reservas, pagos y
dispersiones, que no tienen evento, así que de un hecho más antiguo que los eventos de su tópico también solo se
buscan copias. Cifras, por módulo: `facts`, `events`, `missing`, `duplicated`, `unexplained` (eventos cuyo
hecho el módulo no tiene) y `factsBeforeTheirEvents`. Ejemplos: el tipo y el hecho.

### projection-matches-ledger

Cuando la proyección de movimientos se ha puesto al día, sus movimientos son las líneas del libro mayor, cuenta por
cuenta. Salvo que la proyección se esté reconstruyendo, un movimiento que no es una línea, o que difiere de ella, es
una falla. Una línea que la proyección todavía no muestra es una falla solo cuando nada de la organización viene en
camino: ningún movimiento sin publicar en la bandeja de salida, ninguno publicado después de la última medición del
atraso del consumidor, esa medición reciente y en cero, nada en sus tópicos de reintentos. Si no, la regla no se
puede evaluar ahora. Un evento en el tópico de fallidos del consumidor no viene en camino: la línea que lleva falta
hasta que se reprocesa, y la regla no se cumple. Cifras: `lines`, `movements`, `missing`, `extra`, `different`,
`accountsDifferent`, `generation`, y, cuando algo falta, `consumerLag`, `consumerRetrying`, `consumerFailed`,
`outboxUnpublished`, `publishedSinceMeasured`. Motivos: `projection_behind`, `lag_not_measured` (el atraso
lleva un minuto sin medirse: puede que el worker esté detenido), `projection_rebuilding`. Ejemplos: las cuentas que
difieren.

### operations-have-entries

Cada operación que mueve dinero tiene su asiento, y cada asiento de una operación tiene su operación: pagos
(completados, sin aplicar o devueltos), devoluciones (la captura de su reserva, o su asiento cuando el pago quedó
sin aplicar, y el asiento que deshace los cargos), reembolsos (la captura de su reserva), dispersiones (un asiento
por cada paso que mueve dinero: solicitud, cancelación, pago por el banco, rechazo, devolución) y ajustes de
conciliación aprobados. Cada módulo compara sus operaciones con los asientos que, según el libro mayor, vienen de
ellas. Cifras, por módulo: `operations`, `entries`, `withoutEntry`, `entriesWithoutOperation`. Ejemplos: las
operaciones o los asientos.

### reconciliation-explained

En una organización inscrita en la conciliación, lo que el cuadre de la conciliación deja sin explicar es cero: el
saldo de la cuenta de compensación del riel es igual al saldo final del último archivo conciliado, más lo que está
en tránsito, menos las diferencias abiertas. Cifras: `enrolled`, `ledgerBalance`, `closingBalance`, `inTransit`,
`openDifferences`, `openAmount`, `unexplained`. Notas: `not_enrolled` (no hay nada que cuadrar), `no_file_yet`
(todo lo que tiene el libro mayor está en tránsito).

### seal-chain-verifies

La cadena de sellos de la organización pasa la verificación: cada asiento sellado está como se selló, y cada sello
sigue al anterior (la misma verificación que `make seals-verify`, ejecutada completa en cada evaluación). Cifras:
`seals`, `entries`, `mismatches`, `warnings`, `waitingEntries`. Ejemplos: los asientos o los sellos que no
coinciden.

## Lo que cuesta

La mayoría de las reglas leen todo el historial de la organización, cada regla en una instantánea de solo lectura
propia, así que una evaluación crece con la organización. No se bloquea ninguna fila, y el camino del dinero nunca
espera a una evaluación.

Una evaluación toma su organización: mientras la tiene tomada, no empieza ninguna otra evaluación de ella. Un
proceso al que matan a mitad de una deja la organización tomada, y durante cinco minutos a quien pida otra se le
dice que hay una en curso; un proceso que se detiene en orden suelta lo que había tomado
([ADR 229](adr/0229-a-stopping-process-releases-its-claims.md)).
