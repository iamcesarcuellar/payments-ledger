# Glosario

[English](../glossary.md) <!-- source: sha256 30984ddf711e9b6a -->

Las palabras del producto, cada una con un solo significado, la única palabra que tiene en el español de Colombia y el
nombre que lleva en el código: una clase, una tabla, un valor de un enum o un comando. Para quien lee los documentos, la
API o el código. Los documentos usan estas palabras, y ninguna otra, para estas cosas, en cada idioma;
[donde un término tenía más de una candidata](#donde-un-término-tenía-más-de-una-candidata) dice qué palabra en español
se eligió y por qué.

## Organizaciones y acceso

| Término | En inglés | Qué es | En el código |
| --- | --- | --- | --- |
| organización | organization | El inquilino: cada cuenta, cada asiento y cada operación pertenecen a una ([ADR 8](../adr/0008-active-organization.md)). | `identity.organizations` |
| usuario | user | Una persona que inicia sesión en el panel. | `identity.users` |
| membresía | membership | El lugar de un usuario en una organización, con un rol. | `identity.memberships` |
| rol | role | Lo que puede hacer un miembro: propietario, administrador, operador u observador ([los permisos de cada uno](../api/README.md#roles-and-permissions)). | `Role` |
| permiso | permission | El derecho a un tipo de operación, que la operación declara y que se verifica antes de leer su contenido ([ADR 113](../adr/0113-the-permission-before-the-content.md)). | `Permission` |
| token de API | API token | La credencial de un programa: un secreto que se guarda como su SHA-256, con alcances ([ADR 101](../adr/0101-api-tokens-with-a-fingerprint-and-scopes.md)). | `identity.api_tokens` |
| alcance | scope | Un permiso que tiene un token de API. | `scopes` de `identity.api_tokens` |
| sesión | session | La credencial de una persona que inició sesión en el panel, una cookie del mismo origen ([ADR 4](../adr/0004-panel-session-same-origin-cookie.md)). | `identity.sessions` |
| invitación | invitation | La forma en que una persona entra a una organización ([ADR 156](../adr/0156-people-join-through-invitations.md)). | `identity.invitations` |
| actor | actor | Quién hizo algo: una persona, un token de API o el sistema ([ADR 48](../adr/0048-system-actor.md)). | `ActorKind`: `PERSON`, `TOKEN`, `SYSTEM` |
| evento de seguridad | security event | Un hecho sobre el acceso, que se guarda en una bitácora que solo crece ([ADR 181](../adr/0181-security-events-are-kept-in-a-trail-that-only-grows.md)). | `identity.security_events`, `SecurityEventKind` |
| clave de idempotencia | idempotency key | El encabezado que un programa cliente envía con una escritura, para que un reintento reciba el efecto y la respuesta del primer intento ([ADR 24](../adr/0024-idempotency-by-header-and-fingerprint.md)). | `Idempotency-Key`, `common.idempotency_keys` |
| huella | fingerprint | El resumen de la solicitud de una escritura, que se guarda con su clave de idempotencia: la misma clave con otra solicitud se rechaza. | `Fingerprints` |

## Cuentas

| Término | En inglés | Qué es | En el código |
| --- | --- | --- | --- |
| plan de cuentas | chart of accounts | Las cuentas de una organización, escritas con ella a partir de un catálogo versionado que también actualiza el plan ([ADR 16](../adr/0016-starter-chart-with-the-organization.md)). | `accounts.charts`, `ChartInstaller`, `ChartUpgrader` |
| cuenta | account | Donde el libro mayor registra dinero, de una sola clase de cuenta. | `accounts.accounts` |
| clase de cuenta | account type | Activo, pasivo, patrimonio, ingresos o gastos; le da a una cuenta su naturaleza. | `AccountType`, `NormalSide` |
| cuenta agrupadora | group account | Una cuenta que reúne a otras y no recibe asientos. | `AccountKind.GROUP` |
| cuenta auxiliar | posting account | Una cuenta que recibe asientos, en una moneda. | `AccountKind.POSTING` |
| función de sistema | system purpose | El nombre estable con el que un módulo encuentra una cuenta de sistema, como la cuenta de compensación del riel. | `AccountPurpose` |
| restricción de saldo | balance constraint | Si el saldo de una cuenta no puede quedar por debajo de cero (`non_negative`) o no tiene restricción (`none`). | `BalanceConstraint` |
| titular | holder | El cliente o el comercio a quien pertenece una billetera, con su documento. | `accounts.holders`, `HolderKind` |
| billetera | wallet | Una cuenta de pasivo de un titular en una moneda, que no puede quedar por debajo de cero ([ADR 15](../adr/0015-wallets-are-ledger-accounts.md)). | `accounts.wallets` |
| moneda | currency | Una moneda del libro mayor; COP y USD vienen con él. Cada asiento cuadra en cada moneda. | `accounts.currencies` |
| unidad menor | minor unit | La unidad más pequeña de una moneda: cada monto es un entero de ella ([ADR 25](../adr/0025-money-in-integers.md)). | `Money` |

## Asientos, saldos y reservas

| Término | En inglés | Qué es | En el código |
| --- | --- | --- | --- |
| asiento | entry | Un asiento contable: dos o más líneas cuyos débitos suman lo mismo que sus créditos, numerado, y que nunca se cambia ni se borra ([ADR 21](../adr/0021-journal-entry-model.md)). | `ledger.entries`, `Entry`, `EntryKind` |
| línea | line | Un débito o un crédito de un asiento, en una cuenta auxiliar. | `ledger.entry_lines`, `Line`, `Side` |
| reversión | reversal | Un asiento nuevo que deshace otro y queda enlazado con él. | `EntryKind.REVERSAL` |
| saldo contable | ledger balance | Lo que tiene una cuenta: sus líneas sumadas del lado de su naturaleza. | `Balance.balance` |
| saldo disponible | available balance | El saldo contable menos lo que apartan las reservas: lo que se puede gastar. | `Balance.available()` |
| cuenta de alta concurrencia | hot account | Una cuenta sin restricción de saldo, como la cuenta de compensación del riel: su saldo se forma incorporando deltas, así que en ella los asientos no se esperan unos a otros ([ADR 22](../adr/0022-balances-and-hot-accounts.md)). | `BalanceConstraint.NONE` |
| delta de saldo | balance delta | Lo que un asiento le suma al saldo de una cuenta de alta concurrencia, guardado aparte hasta que el worker lo incorpora. | `ledger.balance_deltas`, `BalanceFolder` |
| reserva | hold | Dinero apartado en el saldo de una cuenta, sin asiento, hasta que se captura, se libera o vence ([ADR 28](../adr/0028-holds-set-aside-in-the-balance.md)). | `ledger.holds`, `Hold`, `HoldStatus` |
| captura | capture | El asiento que toma el dinero de una reserva, todo o una parte, una sola vez ([ADR 29](../adr/0029-single-partial-capture.md)). | `EntryKind.HOLD_CAPTURE`, `HoldStatus.CAPTURED` |
| liberación | release | El fin de una reserva sin asiento: su dinero vuelve a estar disponible. | `HoldStatus.RELEASED` |
| vencimiento | expiry | El fin de una reserva en su fecha, que hace el worker ([ADR 30](../adr/0030-hold-expiry.md)). | `HoldStatus.EXPIRED`, `HoldExpirer` |
| orden de los bloqueos | lock order | El único orden en el que cada transacción toma sus bloqueos ([ADR 58](../adr/0058-lock-order-with-prices-and-charges.md) y las actas que lo modifican). | — |

## Pagos y el riel

| Término | En inglés | Qué es | En el código |
| --- | --- | --- | --- |
| riel | rail | El sistema de pagos inmediatos que mueve dinero entre participantes; aquí, un simulador de este repositorio ([ADR 34](../adr/0034-the-simulated-rail.md)). | `InstantPaymentRail`, `rail-simulator` |
| participante | participant | Una parte del riel, con una clave propia ([ADR 174](../adr/0174-each-participant-brings-its-own-key-to-the-rail.md)); cada organización se vuelve una la primera vez que necesita el riel. | `payments.rail_participants`, `rail.participants` |
| llave | payment key | Un alias, como un número de celular o un correo electrónico, que el directorio del riel resuelve en una billetera ([ADR 40](../adr/0040-payment-keys-and-holder-documents.md)). | `payments.wallet_keys`, `KeyType` |
| directorio de llaves | key directory | La lista de llaves de pago que lleva el riel. | `rail.directory_keys` |
| pago | payment | Un pago entrante: dinero que un pagador envía por el riel a la llave de una billetera, aceptado de inmediato y acreditado cuando el riel liquida ([ADR 35](../adr/0035-accept-then-credit-on-settlement.md)). | `payments.incoming_payments`, `IncomingPayment`, `PaymentStatus` |
| transferencia | transfer | La anotación que hace el riel de un movimiento de dinero entre participantes. | `rail.transfers` |
| liquidación | settlement | El movimiento final que hace el riel con el dinero de una transferencia; nada se acredita antes de ella. | `rail.settlements`, `SettlementNotice` |
| pago sin aplicar | unapplied payment | Un pago que el riel liquidó para una billetera que ya no lo recibe: espera en la cuenta 2600 hasta que se devuelve ([ADR 37](../adr/0037-unapplied-payments.md)). | `PaymentStatus.UNAPPLIED`, `AccountPurpose.INCOMING_PAYMENTS_TO_RETURN` |
| devolución | return | Un pago entero enviado de vuelta a su pagador por el riel; deshace los cargos del pago ([ADR 55](../adr/0055-a-return-undoes-the-charges.md)). | `payments.payment_returns`, `EntryKind.PAYMENT_RETURN` |
| reembolso | refund | Un monto de un pago enviado de vuelta a su pagador por el riel; conserva los cargos del pago y nunca se mezcla con una devolución ([ADR 65](../adr/0065-refunds-are-partial-returns-that-keep-the-charges.md)). | `payments.payment_refunds`, `RefundStatus` |
| cuenta de compensación del riel | rail clearing account | La cuenta de activo 1100: lo que la organización tiene en el riel ([ADR 89](../adr/0089-reconcile-the-account-not-the-operations.md)). | `AccountPurpose.RAIL_CLEARING` |
| código QR | QR code | El código, estático o dinámico, que un pagador escanea para pagarle a una de las llaves activas de una billetera ([ADR 41](../adr/0041-qr-codes.md)). | `QrService` |
| falla simulada | fault | Una falla que el simulador aplica a propósito, a la operación siguiente o hasta que se apaga: un rechazo, lentitud, un duplicado, una respuesta perdida y, en el banco, la devolución de lo que pagó un lote. | `Fault`, `rail.faults`, `bank.faults` |

## Cargos

| Término | En inglés | Qué es | En el código |
| --- | --- | --- | --- |
| tarifa | price | Una versión de los porcentajes que se le cobran a un pago, vigente desde un instante ([ADR 49](../adr/0049-prices-are-versions-in-force-from-an-instant.md)). | `pricing.fee_tariffs`, `FeeTariff` |
| cargo | charge | Lo que se le cobra a un pago, escrito una sola vez con su base, su porcentaje y la versión de su tarifa ([ADR 50](../adr/0050-charges-written-for-good.md)). | `pricing.payment_charges`, `ChargeConcept` |
| comisión | fee | Lo que la organización le cobra a un comercio por un pago. | `ChargeConcept.FEE` |
| IVA | VAT | El impuesto sobre la comisión. | `ChargeConcept.VAT`, `pricing.vat_rates` |
| retención en la fuente | withholding | Un impuesto que se le retiene al pago de un comercio y que se le debe a la autoridad tributaria, acreditado en la cuenta 2500 ([ADR 53](../adr/0053-one-account-for-every-withholding.md)). | `ChargeConcept.WITHHOLDING`, `WithholdingTax`, `pricing.withholding_rules` |
| resumen de retenciones | withholding summary | Lo que se le retuvo a un comercio en un periodo, con lo que necesita un certificado; no es un certificado ([ADR 56](../adr/0056-the-withholding-summary.md)). | `WithholdingSummaryService` |
| plazo de liberación | release schedule | El plazo tras el cual se puede gastar el pago de un comercio: una reserva aparta su neto hasta la fecha de liberación ([ADR 54](../adr/0054-release-schedule-with-holds.md)). | `pricing.release_delays`, `ReleaseDelay` |

## Dispersiones y el banco

| Término | En inglés | Qué es | En el código |
| --- | --- | --- | --- |
| dispersión | payout | Dinero que el titular de una billetera envía a una cuenta bancaria, en un lote del banco; sale de la billetera cuando se solicita ([ADR 59](../adr/0059-payout-leaves-the-wallet-when-requested.md)). | `payouts.payouts`, `Payout`, `PayoutStatus` |
| cuenta de destino | destination | La cuenta bancaria a la que va una dispersión. Copia el nombre y el documento del titular cuando se agrega, y nunca se edita: solo se desactiva ([ADR 68](../adr/0068-payout-destinations-and-limits.md)). | `payouts.destinations` |
| lote | batch | Las dispersiones que toma un corte, enviadas al banco en un archivo. Un corte arma un lote, o más cuando sus dispersiones pasan del tamaño de un lote ([ADR 61](../adr/0061-batches-with-a-fixed-file-and-a-cutoff.md)). | `payouts.batches`, `BatchStatus` |
| corte | cutoff | El momento que cierra un lote: según su horario, o a mano. | `Cutoff`, `BatchCutoffJob` |
| banco | bank | El banco que paga las dispersiones; aquí, un simulador de este repositorio ([ADR 67](../adr/0067-the-simulated-bank.md)). | `PayoutBank`, `SimulatorBank` |
| archivo bancario | bank file | El archivo de un lote, o la respuesta del banco a él ([ADR 62](../adr/0062-files-through-an-outbox-and-a-status-query.md)). | `payouts.bank_files`, `bank.files` |
| día hábil | business day | El día del banco simulado, que se cierra a mano ([ADR 63](../adr/0063-the-simulated-bank-day.md)). | `bank.calendar`, `bank.day_closes` |

## Eventos y webhooks

| Término | En inglés | Qué es | En el código |
| --- | --- | --- | --- |
| hecho | fact | Algo que pasó en el libro mayor: una línea de un asiento, un cambio de una reserva, un paso de un pago, una devolución, un reembolso o una dispersión, un hecho de la conciliación, un sello. | — |
| evento | event | Un hecho tal como sale del libro mayor: un mensaje JSON de un tipo y una versión, en su tópico ([ADR 80](../adr/0080-event-schemas-in-the-repository.md)). | `EventCatalog.EventType` |
| tópico | topic | El tópico de Kafka de un tipo de hecho ([los tópicos](../events/README.md#topics)). | `EventCatalog.Topic` |
| bandeja de salida | outbox | La tabla donde cada evento se escribe en la transacción de su hecho, para que el publicador lo publique ([ADR 70](../adr/0070-transactional-outbox-by-polling.md)). | `common.outbox`, `Outbox` |
| carril | lane | Uno de los ocho carriles de la bandeja de salida, elegido por la clave del evento: un solo publicador a la vez publica un carril, el evento más antiguo primero ([ADR 74](../adr/0074-the-relay-keeps-the-order-of-each-key.md)). | `common.outbox_lanes` |
| publicador | relay | El proceso de la API que publica la bandeja de salida en Kafka. | `OutboxRelay` |
| consumidor | consumer | Un proceso del worker que lee un tópico y aplica cada evento una vez. | `EventConsumer`, `ConsumerDefinition` |
| bandeja de entrada | inbox | La tabla donde un consumidor anota cada evento que aplicó, en la transacción del efecto ([ADR 76](../adr/0076-consumers-with-an-inbox-and-manual-commits.md)). | `common.inbox`, `Inbox` |
| tópico de reintentos | retry topic | Donde un consumidor pone un evento que falló, para intentarlo otra vez después de una espera que crece ([ADR 77](../adr/0077-retry-topics-and-a-failed-topic.md)). | `ledger.<consumer>.retry.<n>` |
| tópico de fallidos | failed topic | Donde espera un evento que falló en cada reintento, con su motivo, hasta que se reprocesa. | `ledger.<consumer>.failed`, `make reprocess-failed` |
| simulacro | drill | Una falla que se enciende a mano en un consumidor, en la pila local, la pila de pruebas o el clúster local: rechaza cada evento, o los de una organización, que pasan por los tópicos de reintentos hasta el tópico de fallidos ([ADR 83](../adr/0083-event-operations-on-the-worker.md)). | `Drills`, `make drill-on` |
| proyección | projection | Datos construidos a partir de los eventos para leerlos, y construidos otra vez desde su tópico cuando hace falta ([ADR 78](../adr/0078-fact-topics-never-expire-projections-rebuilt-by-replay.md)). | `MovementProjection` |
| movimiento | movement | Una línea de un asiento tal como la guarda la proyección de movimientos ([ADR 79](../adr/0079-the-movements-projection.md)). | `ledger.movements`, `movement.recorded` |
| reconstrucción por relectura | rebuild by replay | Borrar una proyección y leer otra vez su tópico desde el principio. | `make projection-rebuild` |
| atraso | lag | Qué tan atrás de su tópico va un consumidor, o el publicador de la bandeja de salida ([ADR 85](../adr/0085-consumer-lag-measured-by-the-worker.md)). | `common.consumer_lag` |
| webhook | webhook | Un evento enviado a un destino del webhook: firmado, reintentado y desactivado después de fallar ([ADR 81](../adr/0081-webhooks.md)). | `webhooks` |
| destino del webhook | webhook destination | Una dirección de la organización que recibe los tipos de evento que ella eligió. | `webhooks.endpoints`, `Endpoint` |
| entrega | delivery | Un evento para un destino del webhook, con sus intentos. | `webhooks.deliveries`, `webhooks.attempts` |

## Conciliación

| Término | En inglés | Qué es | En el código |
| --- | --- | --- | --- |
| día de liquidación | settlement day | El día del riel, que se cierra a mano; cada cierre le deja a cada organización inscrita en el riel un archivo de liquidación ([ADR 88](../adr/0088-the-rail-settlement-day-and-its-file.md)). | `rail.settlement_day`, `rail.settlement_closes` |
| archivo de liquidación | settlement file | El archivo que el riel le deja a un participante cuando cierra un día de liquidación, con su posición. El simulador lo llama statement. | `reconciliation.files`, `rail.statements` |
| buzón | mailbox | Donde el riel simulado deja los archivos de liquidación, que se leen por cursor ([ADR 90](../adr/0090-settlement-files-through-a-mailbox-one-effect-each.md)). | `rail.mailbox`, `MailboxService` |
| diferencia | difference | Aquello en lo que un archivo de liquidación y el libro mayor no coinciden, de uno de cinco tipos ([ADR 93](../adr/0093-five-types-of-difference-and-how-each-closes.md)). | `reconciliation.differences`, `DifferenceType` |
| asiento de ajuste | adjusting entry | El asiento que cierra una diferencia, en dos cuentas ([ADR 94](../adr/0094-the-adjusting-entry-and-its-two-accounts.md)). | `EntryKind.RECONCILIATION_ADJUSTMENT` |
| ajuste | adjustment | La propuesta de cerrar una diferencia con un asiento de ajuste: una persona lo propone y otra lo aprueba ([ADR 95](../adr/0095-two-people-for-every-adjustment.md)). El código conserva su primer nombre, resolution ([ADR 114](../adr/0114-the-names-of-the-api.md)). | `reconciliation.resolutions`, `ResolutionService` |
| cuadre de la conciliación | proof of balance | La igualdad entre la cuenta de compensación del riel y el último archivo de liquidación conciliado, con lo que está en tránsito y las diferencias abiertas; lo que sobre debe ser cero ([ADR 96](../adr/0096-the-proof-of-balance.md)). | `ProofService` |

## Reportes, sellos y salud

| Término | En inglés | Qué es | En el código |
| --- | --- | --- | --- |
| extracto | statement | Los movimientos de una cuenta o de una billetera en un periodo, desde la proyección de movimientos ([ADR 104](../adr/0104-statement-from-the-projection-trial-balance-from-the-ledger.md)). | `StatementQueries` |
| balance de prueba | trial balance | Para un periodo y una moneda, el saldo inicial, los débitos, los créditos y el saldo final de cada cuenta auxiliar, leídos del libro mayor en una sola instantánea ([ADR 104](../adr/0104-statement-from-the-projection-trial-balance-from-the-ledger.md)). | `TrialBalanceService` |
| liquidación del comercio | merchant settlement | El reporte de un comercio para un periodo, armado con las líneas de su billetera y atado al libro mayor ([ADR 105](../adr/0105-the-merchant-settlement.md)). | `SettlementService` de `payouts` |
| sello | seal | Un conjunto de asientos de una organización cuya forma canónica pasa por un hash y se encadena al sello anterior; cada asiento está en un sello ([ADR 106](../adr/0106-seals-by-membership-not-by-ranges.md)). | `ledger.seals`, `ledger.sealed_entries`, `SealingJob` |
| cadena de sellos | seal chain | El orden de los sellos de una organización: cada uno guarda el hash del anterior ([ADR 107](../adr/0107-the-canonical-form-and-the-chain.md)). | `ledger.seal_chains` |
| forma canónica | canonical form | La forma fija y versionada de un asiento a la que un sello le calcula el hash. | `CanonicalForm` |
| verificación | verification | Leer otra vez los asientos sellados y compararlos con sus sellos ([ADR 109](../adr/0109-what-the-verification-detects.md)). | `make seals-verify` |
| garantía | guarantee | Una regla que la base de datos hace cumplir por sí misma, una restricción o un trigger, haga lo que haga un servicio; una prueba rompe cada una a propósito ([la lista](../guarantees.md), [ADR 128](../adr/0128-the-inventory-of-guarantees.md)). | `Catalog.Guarantee` de las pruebas |
| invariante | invariant | Una regla que se debe cumplir siempre, verificada en una instantánea de solo lectura por los módulos que tienen sus datos, cada uno su parte ([la lista](../invariants.md)). | `Invariant`, `InvariantEvaluator` |
| salud del sistema | system health | Conteos y edades de todo el sistema, que la API calcula cuando se le piden, a partir de la bandeja de salida y las proyecciones y de lo que el worker midió de sus consumidores y sus trabajos, con un estado según umbrales ([ADR 116](../adr/0116-the-health-of-the-system.md)). | `SystemHealth`, `HealthMetrics` |
| indicador de fondos de los clientes | customer-funds indicator | Lo que se les debe a los clientes, frente al dinero en el riel y en el banco ([ADR 122](../adr/0122-the-customer-funds-indicator.md)). | `OrganizationBalanceService.CustomerFunds` |
| receptor de prueba de webhooks | webhook test receiver | Un destino del webhook dentro del simulador, para las pruebas y la demostración ([ADR 82](../adr/0082-webhook-test-receiver-in-the-simulator.md)). | `receiver.receivers` |

## Operación

| Término | En inglés | Qué es | En el código |
| --- | --- | --- | --- |
| trabajo de fondo | background job | Trabajo que un servicio hace por sí solo según un horario, como sellar o vencer reservas ([los trabajos](../operations/jobs.md)). | métodos `@Scheduled`, `MonitoredJob` |
| objetivo | objective | Una meta para lo que ven los usuarios del producto, con su indicador, su ventana y su presupuesto de errores ([ADR 209](../adr/0209-objectives-their-targets-and-their-windows.md)). | `slo:objective` en `deploy/observability/rules/objectives.yaml` |
| presupuesto de errores | error budget | La parte de las solicitudes, los eventos o el tiempo de un objetivo que puede salir mal en su ventana. | `deploy/observability/rules/objectives.yaml` |
| consumo rápido, consumo lento | fast burn, slow burn | Un presupuesto de errores gastado a más de 14,4 veces, o de 6 veces, el ritmo que lo gastaría en su ventana; cada uno tiene su alerta ([ADR 212](../adr/0212-alerts-by-the-spending-of-the-budget-and-a-few-by-cause.md)). | las alertas `…BudgetFastBurn` y `…BudgetSlowBurn` |
| azul-verde | blue-green | La forma del clúster local en la que una versión nueva sube completa al lado de la que sirve y luego toma todo el tráfico de una vez ([ADR 225](../adr/0225-versions-change-blue-green-not-by-percentages.md)). | `versionChange.blueGreen` del chart |
| análisis | analysis | La medida de los indicadores de los objetivos en una versión nueva, antes y después del cambio, que decide si se queda con el tráfico ([ADR 228](../adr/0228-what-the-analyses-measure-and-their-thresholds.md)). | `AnalysisTemplate` del chart |

## Donde un término tenía más de una candidata

Cada línea nombra la palabra en español que se eligió, frente a cuál y por qué. Una palabra del oficio que no es un
término del producto, como las imágenes del panel, está en [la hoja de estilo del español](spanish-style.md).

- **membership**: «membresía», no «vinculación», que es como un banco recibe a un cliente.
- **idempotency key**: «clave de idempotencia», no «llave», que es la llave de pago; una contraseña es «contraseña».
- **fingerprint**: «huella», para todo resumen que identifica una solicitud, un token o un sello; un hash sigue siendo «hash».
- **chart of accounts**: «plan de cuentas», como se le dice en Colombia, no «catálogo de cuentas».
- **account type**: «clase de cuenta», como se llama el primer nivel de un plan; «tipo de cuenta» es ahorros o corriente, como lo usa el panel para las cuentas bancarias.
- **group account**: «cuenta agrupadora», nunca «grupo» solo, que en un plan es el nivel que sigue a la clase.
- **posting account**: «cuenta auxiliar», como se llaman en los libros las cuentas que reciben asientos; «cuenta de movimiento» se cruzaría con el movimiento de la proyección.
- **system purpose**: «función de sistema», no «propósito del sistema», que se lee como el propósito del sistema entero.
- **wallet**: «billetera», como se le dice en Colombia, no «monedero».
- **line**: «línea», no «partida», que es de la «partida doble».
- **reversal**: «reversión», y «reversar» un asiento, como lo dicen la contabilidad y la banca; volver a una versión anterior es «rollback».
- **hot account**: «cuenta de alta concurrencia», porque casi todo asiento la toca; «cuenta caliente» es un calco, y «concurrida» se dice de un lugar lleno de gente.
- **hold**: «reserva», como lo dicen los servicios de pago (reservar y luego capturar); «retención» es solo el impuesto, «bloqueo» es un bloqueo de la base de datos, y «congelamiento» se lee como una orden de una autoridad.
- **capture**: «captura», la palabra del oficio para tomar un monto reservado; por eso las imágenes del panel no se llaman «capturas», y «cobrar» queda para lo que se le cobra a un pago.
- **expiry**: «vencimiento», como dice la banca de lo que termina en su fecha, no «expiración» ni «caducidad».
- **payment key**: «llave», como llama a sus alias el sistema de pagos inmediatos en el que se basa el riel.
- **unapplied payment**: «pago sin aplicar», no «partida por aplicar», porque es un pago y no una línea de los libros.
- **fault**: «falla simulada», porque «falla» sola es cualquier falla, como la dice el panel.
- **price**: «tarifa», como un servicio de pagos llama a lo que cobra por pago, un porcentaje más un monto fijo; lo que en inglés es un rate es aquí un «porcentaje», y «tasa» queda para lo que se mide, como las solicitudes por segundo.
- **withholding**: «retención en la fuente», o «retención» para abreviar; nada más es una «retención».
- **release schedule**: «plazo de liberación», no «calendario», porque es un plazo y no unas fechas.
- **payout**: «dispersión», como se llaman los pagos a cuentas bancarias; «retiro» es sacar efectivo, y «giro» es una remesa.
- **destination**: «cuenta de destino», porque es una cuenta bancaria; aquello a lo que envían una captura o un webhook es un «destino».
- **bank file**: «archivo bancario», porque es el archivo del lote o la respuesta del banco; «archivo del banco» se lee como solo el del banco.
- **topic**: «tópico», como se les dice en español a los topics de Kafka; «tema» es un asunto.
- **relay**: «publicador», porque publica; «relevo» es un cambio de turno.
- **lag**: «atraso», como se dice que un consumidor va «atrasado»; «rezago» suena a economía.
- **rebuild by replay**: «reconstrucción por relectura», porque el tópico se lee otra vez; «reproducción» evoca un video, y «reprocesar» es lo que les pasa a los eventos del tópico de fallidos.
- **projection**: «proyección», como los sistemas orientados a eventos llaman a lo que construyen para leer, aunque un contador puede leer un pronóstico: su línea aquí dice qué es.
- **settlement file**: «archivo de liquidación», también donde el simulador lo llama statement; «extracto» es el de una cuenta.
- **adjustment**: «ajuste», y su asiento, «asiento de ajuste»: se dice «proponer un ajuste», y no «propuesta de ajuste».
- **proof of balance**: «cuadre de la conciliación», porque «cuadre» es la palabra de los libros, y «prueba» se leería como una de las pruebas del código.
- **merchant settlement**: «liquidación del comercio», siempre completa: «liquidación» sola es la del riel.
- **fast burn, slow burn**: «consumo rápido, consumo lento», no «quema», que es un calco.
- **blue-green**: «azul-verde», como se llama esta forma en español, en vez de dejarla en inglés.
