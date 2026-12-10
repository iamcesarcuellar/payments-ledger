# 115. Invariantes: una lista, comprobada por cada módulo en una instantánea de solo lectura, tres resultados

[English](../../adr/0115-invariants.md) <!-- source: sha256 f10ae126cb519be8 -->

- Estado: aceptada; modificada por [ADR 223](0223-the-stack-under-test-takes-an-abandoned-evaluation-after-a-minute.md), [ADR 229](0229-a-stopping-process-releases-its-claims.md) y [ADR 294](0294-an-evaluation-releases-only-its-own-claim.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Las restricciones de la base de datos y la forma en que escribe el camino del dinero mantienen consistente el libro
mayor; nada miraba todavía los datos después y decía, con números, si las reglas se seguían cumpliendo. Esa
comprobación debe ser la misma desde la API, desde un target de make y desde un trabajo de fondo; debe leer los datos
de cada módulo sin leer el esquema de otro módulo; y nunca debe hacer esperar al camino del dinero.

## Opciones consideradas

1. Un script SQL por regla, que make corre contra cada esquema.
2. Un módulo de invariantes que lee todos los esquemas.
3. Una lista en el módulo común de la plataforma (`common.invariants`), en la que cada módulo comprueba su propia
   parte de cada regla sobre su propio esquema, y un evaluador del módulo común las reúne y guarda los resultados en
   su propio esquema.

## Decisión

La opción 3. La lista es el enum `Invariant` (nombre estable, la frase de lo que exige, los módulos que comprueban una
parte):

| Regla | Qué exige | Partes |
| --- | --- | --- |
| `entries-balance` | cada asiento cuadra en cada moneda (y tiene sus líneas); los débitos del libro mayor son iguales a sus créditos por moneda | ledger |
| `balances-match-lines` | por cuenta, el saldo materializado más los deltas por incorporar es la suma de sus líneas | ledger |
| `held-matches-holds` | por cuenta, lo reservado es la suma de sus reservas activas | ledger |
| `available-not-negative` | ninguna cuenta que no puede quedar por debajo de cero tiene un saldo disponible negativo | ledger |
| `one-event-per-fact` | cada hecho tiene exactamente un evento en la bandeja de salida: cada línea de un asiento, cada paso de una reserva, de un pago, de una devolución, de un reembolso y de una dispersión, cada hecho de la conciliación, cada sello | ledger, payments, payouts, reconciliation |
| `projection-matches-ledger` | una vez que la proyección se pone al día, sus movimientos son las líneas del libro mayor, cuenta por cuenta | ledger |
| `operations-have-entries` | cada operación que mueve dinero tiene su asiento, y cada asiento de una operación tiene su operación | payments, payouts, reconciliation |
| `reconciliation-explained` | en una organización inscrita en la conciliación, lo que el cuadre de la conciliación deja sin explicar es cero | reconciliation |
| `seal-chain-verifies` | la cadena de sellos de la organización pasa la verificación (la verificación que ya existe, ejecutada entera) | ledger |

Cada parte es un bean de su módulo (`LedgerInvariants`, `ProjectionInvariant`, `PaymentInvariants`,
`PayoutInvariants`, `ReconciliationInvariants`) que lee su propio esquema, la bandeja de salida a través de la pieza
común que es su dueña (`OutboxStore.factCounts`, `flow`), y lo que necesita del libro mayor a través de sus interfaces
públicas (`EntryOrigins`, `LedgerTurnover`, `Seals`). El evaluador corre cada regla en una transacción propia, de solo
lectura y repeatable read: las cifras que compara una regla son de un mismo momento, y una transacción de solo lectura
no puede bloquear una fila, así que el camino del dinero nunca la espera; un tiempo límite por sentencia acota cada
regla. El resultado de una regla une los de sus partes: no se cumple si una no se cumple, no se puede evaluar ahora si
una no se puede (y ninguna deja de cumplirse), y se cumple en los demás casos. Los tres resultados son `holds`,
`fails` (con los números que comparó y hasta diez identificadores como ejemplos, nunca datos de personas) y
`not_evaluable` (con el motivo como un código). Una regla que depende de algo que va atrasado por diseño lo dice
en vez de no cumplirse: la proyección, cuyos movimientos pueden estar en camino (`projection_behind`,
`lag_not_measured`, `projection_rebuilding`); los deltas por incorporar se suman al saldo,
así que esa regla es exacta. La regla de los eventos comprueba de forma estricta solo los hechos más recientes que
el plazo de conservación de la bandeja de salida menos un margen, porque los eventos publicados se purgan después de
él (ADR 70), y solo los hechos desde que existen los eventos de su tópico: la bandeja de salida empezó cuando ya
habían ocurrido algunas reservas, pagos y dispersiones, que nunca se publicaron (V017 lo dice), y
`common.event_coverage` guarda, por tópico, el instante en que empiezan sus eventos (el instante en que se aplicó
V017, para esos tres tópicos). Los hechos más antiguos solo se comprueban en busca de copias, y se cuentan como
`factsBeforeTheirEvents`. La primera evaluación de los datos de demostración, antes de que se tuviera esto en cuenta,
falló exactamente en esos hechos de Demo Wallet SAS (7 del libro mayor, 12 de payments, 4 de payouts).

Cuándo: el trabajo del worker (`ledger.invariants.job.*`, cada 30 s) evalúa las organizaciones que tienen un evento en
la bandeja de salida después de lo que cubrió su última evaluación, y otra vez, en cada corrida, aquellas cuya última
evaluación dejó una regla que no se cumple o que no se puede evaluar ahora (una evaluación posterior decide lo que no
se pudo evaluar, y una falla puede terminar sin actividad nueva, como un evento reprocesado);
`POST /api/v1/invariants/evaluations` (propietarios y administradores) evalúa ahora la organización activa, espera
como mucho `ledger.invariants.request-wait` y responde 202 si tarda más; `make
invariants [ORGANIZATION=<id>]` evalúa todas las organizaciones, o una, a través del endpoint de gestión del worker, y
termina con un error cuando una regla no se cumple. Una evaluación a la vez por organización: toma la fila de la
organización en `common.invariant_evaluations` (que se libera cuando termina, y se vuelve a tomar pasado un plazo
si un proceso murió), y a quien la encuentra tomada se le dice. El último resultado de cada regla se guarda en
`common.invariant_results`; cada periodo en el que una regla no se cumple se guarda en `common.invariant_failures` con
el instante en que empezó, los números de su primera y de su última evaluación fallida y el instante en que se
recuperó, y nunca se borra. Una falla nueva se registra en el nivel warning con sus números, y una recuperación, en
info; los contadores `ledger.invariants.evaluations` y `ledger.invariants.results` y el medidor
`ledger.invariants.failing` (organizaciones en las que cada regla no se cumple) los llevan como métricas.
Nada repara lo que encuentra una regla.

## Consecuencias

- Un solo lugar para leer y cambiar la lista; la API, el trabajo y make evalúan las mismas reglas.
- Lo que cuesta: cada regla recorre toda la historia de la organización (sus líneas, sus eventos en la bandeja de
  salida, sus operaciones, sus sellos), así que una evaluación crece con la organización; el trabajo evalúa solo las
  organizaciones con actividad nueva o con una regla que no se cumple, pero cada una de ellas desde el principio (una
  organización con una regla que no se cumple se evalúa en cada corrida hasta que se cumpla). Una transacción larga
  de solo lectura también frena, mientras corre, la limpieza de las versiones viejas de las filas. La hoja de ruta
  dice qué cambia cuando crece el libro mayor. La regla de los eventos depende de interpretar los mensajes de la
  bandeja de salida.
