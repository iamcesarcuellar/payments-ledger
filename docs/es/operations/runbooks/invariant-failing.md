# Una invariante no se cumple

[English](../../../operations/runbooks/invariant-failing.md) <!-- source: sha256 0a6c2dc5412e0cbf -->

Para quien opera el producto: qué significa la alerta de abajo, cómo confirmarla, qué hacer y cómo saber que ya pasó.

Alertas: `InvariantFailing`

Gravedad: critical.

## Qué significa

Las invariantes son reglas que los datos de cada organización deben cumplir en todo momento
([invariantes](../../invariants.md), [ADR 115](../../adr/0115-invariants.md)). El worker las evalúa cada 30 segundos
en las organizaciones con actividad nueva, y otra vez en cada corrida en aquellas donde una regla no se cumple o no se
pudo evaluar, hasta que todas las reglas se cumplen. El medidor `ledger.invariants.failing` cuenta, por regla, las
organizaciones en las que no se cumple; la alerta se dispara de inmediato, identificada por `invariant`.

| Regla | Qué exige |
| --- | --- |
| `entries-balance` | cada asiento cuadra en cada moneda, con todas sus líneas |
| `balances-match-lines` | el saldo de cada cuenta, con los deltas todavía sin incorporar, es la suma de sus líneas |
| `held-matches-holds` | en cada cuenta, lo reservado es la suma de sus reservas activas |
| `available-not-negative` | ninguna cuenta que no pueda quedar en negativo tiene un saldo disponible negativo |
| `one-event-per-fact` | cada hecho tiene exactamente un evento en la bandeja de salida |
| `projection-matches-ledger` | cuando la proyección de movimientos se ha puesto al día, sus movimientos son las líneas del libro mayor, cuenta por cuenta |
| `operations-have-entries` | cada operación que mueve dinero tiene su asiento, y cada asiento de una operación, su operación |
| `reconciliation-explained` | el cuadre de la conciliación no deja nada sin explicar |
| `seal-chain-verifies` | la cadena de sellos de la organización pasa la verificación |

Las invariantes detectan; no evitan ni reparan. Salvo donde esta página diga otra cosa, una regla que no se cumple es
un defecto del producto o un cambio hecho por fuera de él.

## Cómo confirmarlo

1. `make invariants` evalúa ahora cada organización e imprime las reglas que no se cumplen o que no se pueden evaluar,
   por organización, con sus resultados y sus cifras; `ORGANIZATION=<id>` lo limita a una e imprime todas sus reglas.
   Termina con un error mientras una regla no se cumpla. Una falla lleva hasta diez identificadores como ejemplos,
   nunca datos de personas.
2. La pantalla Salud del sistema del panel (<http://127.0.0.1:8701/health>) muestra las invariantes de la organización
   activa a quien puede verlas.
3. En Explore, con Prometheus: `max by (invariant) (ledger_invariants_failing)`. Grafana en <http://127.0.0.1:8703>,
   carpeta Payments ledger: Background work.
4. El worker registra una falla nueva con nivel de advertencia, con sus cifras: en Explore, con Loki,
   `{service_name="ledger-worker"} | severity_text = "WARN"`.

## Qué hacer

Primero guarda la evidencia: la regla, la organización, las cifras, los ejemplos y cuándo empezó. La base de datos
guarda cada falla con su primera y su última evaluación en que no se cumplió, y nunca la borra.

- **`projection-matches-ledger`**: mira primero el consumidor. Un evento en el tópico de fallidos de
  `movements-projection` hace que falte su línea: [Un consumidor rechaza eventos](consumer-refusing-events.md), y luego
  `make invariants` otra vez. Si nada espera y la proyección sigue siendo distinta, reconstrúyela desde su tópico, y
  compara su huella sobre los asientos registrados antes de un instante (un instante ISO), antes de la reconstrucción y
  cuando `make events` muestre que ya se reconstruyó:

  ```sh
  make projection-fingerprint BEFORE=<instant>
  make projection-rebuild
  make projection-fingerprint BEFORE=<instant>
  ```

  La reconstrucción lee `ledger.movements.v1` desde el principio, y [el objetivo de la acumulación](event-backlog.md)
  consume presupuesto hasta que se pone al día. Una regla que sigue sin cumplirse cuando ya se puso al día quiere decir
  que el tópico y el libro mayor no coinciden: un defecto.
- **`reconciliation-explained`**: lo que sobra en el cuadre de la conciliación no es una diferencia para ajustar: una
  línea confirmada tarde, con un instante anterior al corte, aparece ahí hasta la siguiente corrida del worker;
  cualquier otra cosa es un defecto del producto ([conciliación](../../reconciliation.md)).
- **`seal-chain-verifies`**: cambió un asiento sellado o un sello, o se rompió la cadena. `make seals-verify` nombra,
  para cada organización, el primer sello que no coincide y hasta 100 hallazgos. Trátalo como una alteración del libro
  mayor: guarda una copia de la base de datos y del tópico `ledger.seals.v1`, que tiene la huella de cada sello tal
  como se publicó, y manéjalo como un incidente de seguridad.
- **`one-event-per-fact`**: un hecho no tiene evento o tiene más de uno, o un evento nombra un hecho que su módulo no
  tiene.
- **`entries-balance`, `balances-match-lines`, `held-matches-holds`, `available-not-negative` y
  `operations-have-entries`**: las restricciones de la base de datos y el camino del dinero evitan que estas dejen de
  cumplirse. Corre `make seals-verify` para saber si cambiaron asientos sellados, y trata la falla como un defecto o
  una alteración hasta que se explique.

## Cómo saber que ya pasó

- `make invariants` termina sin error.
- `max by (invariant) (ledger_invariants_failing)` es 0, y la alerta se resuelve en la siguiente evaluación de
  Prometheus.
- La falla se cierra con el instante en que se recuperó, y se conserva.

## Qué no hacer

- Nunca cambies saldos, asientos, reservas, sellos ni eventos con SQL para que una regla se cumpla.
- No registres ni reverses un asiento para que las cifras cuadren antes de conocer la causa: un asiento que tapa un
  defecto lo esconde.
- No reconstruyas la proyección para acallar una regla distinta de projection-matches-ledger.
- No apagues la evaluación de las invariantes, y no apagues la alerta.
