# Actas de decisión de arquitectura

[English](../../adr/README.md) <!-- source: sha256 ffa17fb2431d1cbf -->

Cada decisión que se tomó mientras se construía el producto, con su contexto, las opciones consideradas, la decisión y sus
consecuencias, en el formato corto de MADR. Para quien quiera saber por qué el código es como es.

Las actas son historia y nunca se reescriben: una decisión que cambia recibe un acta nueva, cuyo estado dice qué acta
modifica o reemplaza, y el estado del acta anterior lo dice de vuelta. [Veinte decisiones para leer primero](read-first.md)
son una forma de entrar; abajo, cada acta por tema y por número. `make reference` escribe las dos listas a partir de las
actas, salvo el tema de cada una, y `make lint` falla cuando la numeración, un estado o una lista no están en orden
([ADR 279](0279-the-register-of-decisions-is-checked.md)).

## Por tema

<!-- decisions: by topic -->
### El repositorio y su arquitectura

- [1](0001-one-repository-three-services.md) Un repositorio, tres servicios de Java y un panel aparte
- [2](0002-module-boundaries.md) Fronteras de los módulos: módulos de Maven ahora, pruebas de arquitectura encima
- [3](0003-virtual-threads.md) Hilos virtuales para atender las solicitudes
- [5](0005-identifiers.md) Identificadores: UUID versión 7, asignados por la aplicación
- [6](0006-plain-sql-migrations.md) Migraciones de la base de datos en SQL simple, que la API ejecuta al arrancar
- [13](0013-explicit-sql-on-the-money-path.md) SQL explícito en el camino del dinero, Spring Data JPA para los datos administrativos
- [26](0026-accounts-and-ledger-seams.md) El módulo de cuentas y el libro mayor se encuentran a través de lo que declara el de cuentas
- [27](0027-worker-runs-module-jobs.md) El worker corre los trabajos de fondo de los módulos y no ofrece ninguna API
- [32](0032-migration-history-in-public.md) El historial de las migraciones se queda en el esquema public
- [45](0045-worker-assembles-modules.md) El worker reúne los módulos cuyos puntos de entrada usan sus trabajos
- [135](0135-where-the-ledger-takes-its-time-from.md) De dónde toma la hora el libro mayor
- [152](0152-postgresql-19-waits-until-after-the-first-version.md) PostgreSQL 19 espera hasta después de la primera versión
- [204](0204-the-java-services-stay-on-javas-long-term-support-release.md) Los servicios de Java se quedan en la versión de soporte a largo plazo de Java
- [293](0293-identifiers-of-one-millisecond-keep-their-order.md) Los identificadores de un mismo milisegundo conservan el orden en que se hicieron

### Organizaciones, personas y acceso

- [4](0004-panel-session-same-origin-cookie.md) Sesiones del panel: una cookie del mismo origen, no tokens en el navegador
- [8](0008-active-organization.md) Una organización activa por solicitud, elegida por un encabezado
- [101](0101-api-tokens-with-a-fingerprint-and-scopes.md) Tokens de API: un secreto que se guarda como su SHA-256, con alcances, no un estándar de autorización
- [102](0102-what-only-a-person-does.md) Lo que solo hace una persona
- [103](0103-the-actor-of-what-a-token-does.md) Lo que hace un token se registra a su nombre, y el tipo viaja en el identificador
- [112](0112-the-permission-of-each-operation.md) El permiso de cada operación, dicho por una anotación y mostrado en el documento OpenAPI
- [113](0113-the-permission-before-the-content.md) El permiso que declara una operación se comprueba antes de leer su contenido
- [136](0136-old-sessions-are-deleted.md) Las sesiones se borran una semana después de terminar
- [139](0139-the-csrf-token-lasts-as-long-as-its-session.md) El token CSRF dura lo mismo que su sesión
- [155](0155-failed-sign-ins-wait-longer-each-time.md) Los inicios de sesión fallidos esperan más cada vez, por cuenta de usuario y por dirección
- [156](0156-people-join-through-invitations.md) Las personas entran por invitación, y las creaciones de cuentas de usuario se cuentan por dirección
- [157](0157-passwords-long-not-common-and-argon2id.md) Contraseñas: largas, ninguna de las más comunes, con hash Argon2id
- [158](0158-host-prefixed-cookies-over-tls.md) Por TLS, las dos cookies son Secure y llevan el prefijo __Host-
- [159](0159-the-csrf-token-is-read-only-from-its-header.md) El token CSRF se lee solo de su encabezado
- [161](0161-requests-are-counted-per-credential-and-per-address.md) Las solicitudes se cuentan por credencial y por dirección, en cada instancia
- [185](0185-a-second-factor-other-providers-and-password-recovery-wait.md) Un segundo factor, otros proveedores y la recuperación de la contraseña esperan
- [186](0186-the-systems-health-stays-in-sight-of-every-role.md) La salud del sistema queda a la vista de cada rol
- [205](0205-a-person-changes-their-own-password.md) Una persona cambia su propia contraseña

### Las convenciones de la API

- [7](0007-api-errors-problem-types.md) Los errores de la API como problemas del RFC 9457 con tipos documentados
- [18](0018-cursor-pagination.md) Paginación por cursor y búsqueda por trigramas para las listas largas
- [24](0024-idempotency-by-header-and-fingerprint.md) Idempotencia por encabezado y huella, guardada con el efecto
- [86](0086-replays-without-the-secret.md) Una repetición idempotente deja por fuera un secreto que se muestra una sola vez
- [114](0114-the-names-of-the-api.md) Los nombres de la API siguen un solo vocabulario
- [133](0133-text-the-database-cannot-keep.md) El texto que la base de datos no puede guardar se rechaza en la puerta
- [141](0141-a-period-that-does-not-start-before-it-ends-is-refused.md) Se rechaza un periodo que no empieza antes de terminar
- [162](0162-requests-have-limits-of-size-and-shape.md) Las solicitudes tienen límites de tamaño y de forma
- [206](0206-a-refusal-of-the-database-is-answered-for-the-rule-that-refused-it.md) Un rechazo de la base de datos se responde según la regla que rechazó
- [286](0286-each-record-of-the-api-has-a-schema-of-its-own.md) Cada record que la API lee o responde tiene su propio esquema en el documento OpenAPI
- [287](0287-the-api-is-described-beside-its-code.md) La API se describe junto a su código, y cada operación termina con los mismos cuatro párrafos
- [290](0290-the-catalogue-of-errors-and-the-simulators-routes-come-from-the-code.md) El catálogo de errores y las rutas de los simuladores salen del código
- [295](0295-every-answer-says-what-happened.md) Cada respuesta dice lo que pasó, igual en cada camino
- [297](0297-the-document-declares-what-the-api-answers.md) El documento de la API declara lo que la API responde y lo que rechaza

### Cuentas y billeteras

- [14](0014-chart-of-accounts-model.md) Plan de cuentas: cinco clases, cuentas agrupadoras y auxiliares, funciones de sistema, códigos exclusivos
- [15](0015-wallets-are-ledger-accounts.md) Las billeteras son cuentas del libro mayor: una por titular y moneda, numeradas con un contador por organización
- [16](0016-starter-chart-with-the-organization.md) El plan de cuentas inicial se escribe con la organización, y un catálogo versionado actualiza los planes viejos
- [19](0019-starter-chart-codes-follow-no-official-catalogue.md) Los códigos del plan de cuentas inicial no siguen ningún catálogo oficial
- [236](0236-the-chart-upgrader-runs-every-minute.md) La actualización de los planes de cuentas corre cada minuto, no solo cuando arranca la API

### Asientos, saldos y reservas

- [21](0021-journal-entry-model.md) Los asientos: líneas numeradas que cuadran, que la base de datos comprueba y nunca deja cambiar
- [22](0022-balances-and-hot-accounts.md) Saldos: actualizados directamente donde no pueden quedar en negativo, formados incorporando deltas en lo demás
- [25](0025-money-in-integers.md) El dinero en enteros de la unidad menor, con límites que caben en un número JSON
- [28](0028-holds-set-aside-in-the-balance.md) Las reservas apartan dinero en el saldo; no son asientos
- [29](0029-single-partial-capture.md) Una reserva se captura una vez, toda o una parte, con un asiento que la nombra
- [30](0030-hold-expiry.md) Las reservas vencen en su fecha para las capturas; el worker vuelve a dejar disponible el dinero
- [33](0033-capture-by-the-side-that-lowers.md) Una captura saca el dinero de la cuenta de la reserva por el lado que la disminuye
- [48](0048-system-actor.md) Lo que no hace ninguna persona lo registra el actor del sistema
- [57](0057-operations-resolve-their-own-holds-and-entries.md) Las reservas y los asientos que vienen de una operación solo los resuelve y los deshace su propio módulo
- [132](0132-the-turnover-limit-of-accounts-moved-by-deltas.md) El límite de los totales acumulados de las cuentas que se mueven por deltas
- [134](0134-rules-the-database-takes-over.md) Reglas que asume la base de datos, y reglas que se quedan en los servicios
- [138](0138-the-workers-jobs-take-one-item-at-a-time.md) Los trabajos del worker toman lo que espera de uno en uno

### El orden de los bloqueos

- [23](0023-lock-order.md) Un solo orden de los bloqueos para los asientos, el cierre y la reapertura
- [31](0031-lock-order-with-holds.md) Un solo orden de los bloqueos para los asientos, las reservas, el cierre y la reapertura
- [44](0044-lock-order-with-payments.md) Un solo orden de los bloqueos para pagos, devoluciones, asientos, reservas, cierres y reaperturas
- [58](0058-lock-order-with-prices-and-charges.md) Un solo orden de los bloqueos para pagos, tarifas, cargos, devoluciones, asientos, reservas, cierre y reapertura
- [66](0066-lock-order-with-payouts-and-refunds.md) Un solo orden de los bloqueos para dispersiones, lotes, reembolsos, pagos, tarifas, cargos, devoluciones, asientos, reservas, cierre y reapertura
- [84](0084-lock-order-with-events-and-webhooks.md) Un solo orden de los bloqueos con la bandeja de salida, la bandeja de entrada y los webhooks
- [99](0099-lock-order-with-reconciliation.md) Un solo orden de los bloqueos con la conciliación
- [111](0111-lock-order-with-tokens-and-seals.md) Un solo orden de los bloqueos con los tokens y los sellos
- [280](0280-reconciliation-locks-in-the-order-each-path-takes.md) Las filas de la conciliación se bloquean en el orden que toma cada camino, detrás de la fila de la organización

### Pagos entrantes y el riel

- [34](0034-the-simulated-rail.md) El riel de pagos inmediatos es un simulador de este repositorio: lo que es y lo que no es
- [35](0035-accept-then-credit-on-settlement.md) Pagos entrantes: aceptar de inmediato, acreditar solo cuando el riel liquida
- [36](0036-one-effect-per-rail-message.md) Cada mensaje del riel tiene un solo efecto
- [37](0037-unapplied-payments.md) Los pagos sin aplicar esperan en la cuenta 2600 hasta que se devuelven
- [38](0038-returns-with-a-hold.md) Una devolución aparta el dinero con una reserva hasta que el riel responde
- [39](0039-rail-messages.md) Mensajes del riel con la estructura de ISO 20022, escritos por código propio, y ningún esquema en el repositorio
- [40](0040-payment-keys-and-holder-documents.md) Las llaves están en el libro mayor y en el directorio del riel, o en ninguno; los titulares llevan su documento
- [41](0041-qr-codes.md) Códigos QR con la estructura del modo presentado por el comercio y un identificador propio del simulador
- [42](0042-signed-rail-messages.md) Cada mensaje entre el riel y el libro mayor se firma con un secreto compartido, uno por participante
- [43](0043-simulator-state.md) El simulador guarda su estado en un esquema propio en el PostgreSQL de la pila
- [46](0046-idempotent-writes-that-wait-for-the-rail.md) Las escrituras idempotentes que esperan al riel guardan su respuesta después de la respuesta del riel
- [47](0047-panel-and-simulator.md) El panel llega al simulador por su propio origen y dibuja él mismo los códigos QR
- [69](0069-partial-returns-in-the-simulated-rail.md) El riel simulado liquida varias devoluciones de una transferencia hasta lo que liquidó
- [145](0145-the-official-iso-20022-schemas-are-downloaded-not-copied.md) Los esquemas oficiales de ISO 20022 se descargan cuando corre la comprobación, nunca se copian
- [153](0153-the-official-iso-20022-schemas-are-checked-by-hand.md) Los mensajes se comprueban a mano contra los esquemas oficiales de ISO 20022
- [174](0174-each-participant-brings-its-own-key-to-the-rail.md) Cada participante le lleva al riel su propia clave
- [291](0291-a-retry-that-meets-its-twins-key-answers-it.md) Un reintento que encuentra la llave que registró su gemelo la responde

### Cargos, impuestos y el plazo de liberación

- [49](0049-prices-are-versions-in-force-from-an-instant.md) Las tarifas son versiones vigentes desde un instante, ordenadas frente a los pagos por el bloqueo de tarifas de la organización
- [50](0050-charges-written-for-good.md) Lo que se le cobró a un pago se escribe una sola vez, con su base, su porcentaje y su versión, y nunca cambia
- [51](0051-charges-in-integers-withholdings-first.md) Los cargos se calculan en enteros, cada uno redondeado con la mitad hacia arriba, y las retenciones van primero si no caben
- [52](0052-charges-are-lines-of-the-payment-entry.md) Los cargos de un pago son líneas de su único asiento
- [53](0053-one-account-for-every-withholding.md) Cada retención se acredita a una sola cuenta, la 2500; su impuesto lo dice el cargo
- [54](0054-release-schedule-with-holds.md) El plazo de liberación mantiene aparte el neto de un pago con una reserva que vence en su fecha de liberación
- [55](0055-a-return-undoes-the-charges.md) Una devolución le da al pagador el monto completo y deshace los cargos del pago
- [56](0056-the-withholding-summary.md) El resumen de retenciones reúne lo que necesita un certificado; no es un certificado

### Dispersiones, reembolsos y el banco

- [59](0059-payout-leaves-the-wallet-when-requested.md) El dinero de una dispersión sale de la billetera cuando se solicita, con un asiento
- [60](0060-one-entry-per-payout-step.md) Un asiento por cada paso de una dispersión, y la cuenta 2700 para lo que una billetera cerrada ya no recibe
- [61](0061-batches-with-a-fixed-file-and-a-cutoff.md) Lotes de dispersiones: un corte, un tamaño y un archivo que se genera una sola vez
- [62](0062-files-through-an-outbox-and-a-status-query.md) Archivos por la bandeja de salida del banco, leída por cursor, y una consulta de estado; no avisos del banco
- [63](0063-the-simulated-bank-day.md) El día hábil del banco simulado se cierra a mano, y sus resultados dependen solo de los datos
- [64](0064-each-bank-answer-has-one-effect.md) Un solo efecto por respuesta del banco: repetida, demorada, perdida, contradictoria, y la devolución antes del pago
- [65](0065-refunds-are-partial-returns-that-keep-the-charges.md) Un reembolso, devolución parcial por el riel, conserva los cargos y nunca se mezcla con una devolución completa
- [67](0067-the-simulated-bank.md) El banco simulado vive en el simulador, firmado como el riel, detrás de la interfaz de banco propia del libro mayor
- [68](0068-payout-destinations-and-limits.md) Las cuentas de destino copian al titular y nunca cambian; el banco decide sobre un código que no está en su directorio
- [72](0072-a-cut-batches-what-it-sees.md) Un corte arma un lote con las dispersiones que ve cuando empieza
- [73](0073-batch-files-need-the-close-permission.md) El archivo de un lote se descarga con el permiso que cierra los lotes

### Eventos y webhooks

- [70](0070-transactional-outbox-by-polling.md) Cada hecho sale por una bandeja de salida transaccional, publicada por sondeo
- [71](0071-event-catalogue-topics-and-keys.md) Un tópico por tipo de hecho, con la cuenta como clave, y qué orden se cumple
- [74](0074-the-relay-keeps-the-order-of-each-key.md) El publicador conserva el orden de cada clave: toma cada carril mientras lo publica y marca el prefijo confirmado
- [75](0075-the-api-does-not-depend-on-kafka.md) La API no depende de Kafka
- [76](0076-consumers-with-an-inbox-and-manual-commits.md) Los consumidores aplican cada evento una vez: una bandeja de entrada en la transacción del efecto, y offsets confirmados a mano
- [77](0077-retry-topics-and-a-failed-topic.md) Tópicos de reintentos con esperas que crecen, un tópico de fallidos con el motivo, y una operación para reprocesar
- [78](0078-fact-topics-never-expire-projections-rebuilt-by-replay.md) Los tópicos de hechos nunca vencen, y las proyecciones se reconstruyen leyéndolos otra vez
- [79](0079-the-movements-projection.md) La proyección de movimientos: filas con clave, saldos sumados al leerlos, frescura comprobada contra el libro mayor, y una huella
- [80](0080-event-schemas-in-the-repository.md) Los esquemas de los eventos son archivos JSON Schema versionados en el repositorio
- [81](0081-webhooks.md) Webhooks: una entrega por evento y destino, con reintentos, firma, rotación inmediata y desactivación tras fallas
- [82](0082-webhook-test-receiver-in-the-simulator.md) El receptor de prueba de webhooks vive en el simulador
- [83](0083-event-operations-on-the-worker.md) Las operaciones de los eventos corren en el endpoint de gestión del worker, por medio de make
- [85](0085-consumer-lag-measured-by-the-worker.md) El atraso de los consumidores lo mide el worker, y la API lo lee de la base de datos
- [87](0087-the-relays-producer-never-gives-up-a-send-a-round-waits-for.md) El productor del publicador nunca abandona un envío mientras una ronda lo espera
- [131](0131-the-relays-producer-as-a-seam.md) El publicador recibe su productor; no lo construye él
- [137](0137-a-lane-stops-at-an-event-refused-for-good.md) Un carril de la bandeja de salida se detiene en un evento que Kafka rechaza de forma definitiva
- [140](0140-the-events-say-adjustment.md) Los eventos dicen «adjustment» antes de que se congelen sus contratos
- [144](0144-a-worker-may-run-some-consumers-only.md) Un worker puede correr solo algunos de los consumidores
- [170](0170-webhook-destinations-never-point-inside-a-network.md) Los destinos del webhook nunca apuntan dentro de una red
- [171](0171-a-webhook-signature-is-checked-within-five-minutes.md) La firma de un webhook se comprueba con un margen de cinco minutos, por detrás o por delante
- [172](0172-an-unreachable-attempt-tells-nothing-of-why.md) Un intento que no llegó a su destino no dice nada del porqué
- [260](0260-a-reads-events-are-applied-in-one-transaction.md) Los eventos de una lectura se aplican en una transacción
- [267](0267-a-stopping-service-ends-what-it-began.md) Un servicio que se detiene termina lo que empezó con sus eventos
- [270](0270-a-consumer-that-dies-gives-up-its-partitions-after-15-seconds.md) Un consumidor que muere cede sus particiones a los 15 segundos
- [292](0292-the-relay-no-longer-counts-copies.md) El publicador ya no cuenta las copias que envía

### Conciliación

- [88](0088-the-rail-settlement-day-and-its-file.md) El día de liquidación del riel se cierra a mano, y cada cierre le deja a cada participante el archivo de su posición
- [89](0089-reconcile-the-account-not-the-operations.md) Conciliar la cuenta de compensación del riel, no una tabla de operaciones
- [90](0090-settlement-files-through-a-mailbox-one-effect-each.md) Archivos de liquidación por un buzón leído por cursor, cada uno con un solo efecto, validado entero antes de aplicar nada
- [91](0091-the-ledger-side-as-a-third-consumer.md) El lado del libro mayor en la conciliación es un tercer consumidor del tópico de movimientos
- [92](0092-matching-as-a-function-of-two-sets.md) El emparejamiento es una función de dos conjuntos, por elementos, y espera la copia del libro mayor
- [93](0093-five-types-of-difference-and-how-each-closes.md) Cinco tipos de diferencia, y cómo se cierra cada uno
- [94](0094-the-adjusting-entry-and-its-two-accounts.md) El asiento de ajuste: lo fija la diferencia, en dos cuentas, y un sobrante no es un ingreso
- [95](0095-two-people-for-every-adjustment.md) Dos personas para cada ajuste, y la base de datos rechaza que sea una sola
- [96](0096-the-proof-of-balance.md) El cuadre de la conciliación, la foto de cada archivo y lo que nada explica
- [97](0097-differences-the-simulator-puts-on-purpose.md) Las diferencias que el simulador pone a propósito en un archivo, elegidas solo por los datos
- [98](0098-the-events-of-reconciliation.md) Los hechos de la conciliación salen como eventos de un tópico propio, con la cuenta de compensación como clave
- [100](0100-demo-entries-on-the-clearing-account-put-right.md) Los asientos manuales de la demostración en la cuenta de compensación del riel se corrigen antes de su primer archivo de liquidación
- [220](0220-a-run-that-leaves-a-mailbox-unread-is-a-failed-run.md) Una corrida que deja un buzón sin leer es una corrida fallida

### Reportes, sellos, invariantes y salud

- [104](0104-statement-from-the-projection-trial-balance-from-the-ledger.md) El extracto, desde la proyección; el balance de prueba, desde el libro mayor, en una sola instantánea
- [105](0105-the-merchant-settlement.md) La liquidación del comercio: armada con las líneas de la billetera, atada al libro mayor
- [106](0106-seals-by-membership-not-by-ranges.md) Sellos por pertenencia, no por rangos
- [107](0107-the-canonical-form-and-the-chain.md) Una forma canónica fija, versionada, y una cadena por organización
- [108](0108-the-seal-as-an-event.md) Cada sello sale como un evento, con su organización como clave, en un tópico que nunca vence
- [109](0109-what-the-verification-detects.md) Lo que la verificación detecta, y lo que no
- [110](0110-the-limits-of-reports.md) Los límites de los reportes
- [115](0115-invariants.md) Invariantes: una lista, comprobada por cada módulo en una instantánea de solo lectura, tres resultados
- [116](0116-the-health-of-the-system.md) La salud del sistema: conteos y edades de todo el sistema, medidos por el worker, con estados según umbrales
- [121](0121-what-the-invariants-detect.md) Lo que detectan las invariantes, y lo que no
- [122](0122-the-customer-funds-indicator.md) El indicador de fondos de los clientes: lo que se les debe frente al dinero en el riel y en el banco
- [218](0218-the-panel-and-the-dashboards-read-one-computation-of-health.md) El panel y los tableros leen un solo cálculo de la salud
- [223](0223-the-stack-under-test-takes-an-abandoned-evaluation-after-a-minute.md) La pila de pruebas toma una evaluación abandonada de las invariantes después de un minuto
- [229](0229-a-stopping-process-releases-its-claims.md) Un proceso que se detiene libera las evaluaciones que tomó
- [294](0294-an-evaluation-releases-only-its-own-claim.md) Una evaluación solo suelta su propio reclamo, y una organización ocupada no es una que falla

### El panel

- [11](0011-panel-stack.md) La pila del panel: React, Tailwind CSS con primitivas de Radix, TanStack Query e i18next
- [117](0117-the-dashboard.md) El tablero: tres lecturas, cada cifra del libro mayor o de su proyección, días en la zona horaria de los cortes
- [118](0118-t-accounts-and-the-trail.md) Las cuentas T desde la API, y el recorrido de una operación por los orígenes de los asientos
- [119](0119-the-menu-and-the-shared-components.md) Un menú por grupos, y componentes compartidos para cada estado, tabla, lista y confirmación
- [120](0120-pages-loaded-by-route.md) Cada página del panel se carga la primera vez que se visita
- [283](0283-the-panel-speaks-its-readers-language.md) El panel habla el idioma de quien lo lee, y dice el inglés de la API según su tipo o su forma

### Las pruebas y el CI

- [123](0123-how-the-backend-is-tested.md) Cómo se prueba el backend, y qué se prueba después
- [124](0124-a-test-database-of-the-project.md) Una base de datos de pruebas del proyecto, no contenedores que las pruebas arrancan
- [125](0125-properties-with-a-harness-of-our-own.md) Pruebas de propiedades con un pequeño arnés propio
- [126](0126-what-a-concurrency-test-asserts.md) Lo que afirma una prueba de concurrencia
- [127](0127-the-tests-point-of-failure.md) El punto de falla de las pruebas: una conexión cortada en un paso elegido
- [128](0128-the-inventory-of-guarantees.md) El inventario de garantías, y una prueba para cada una
- [129](0129-two-sizes-of-run-and-the-tests-clock.md) Dos tamaños de corrida, y el reloj del producto en manos de las pruebas
- [130](0130-one-test-application.md) Una sola aplicación de pruebas: la API y los trabajos del worker, con dobles en los puertos
- [142](0142-contracts-live-in-the-repository-and-are-compared-with-main.md) Los contratos viven en el repositorio y se comparan con main
- [143](0143-the-full-stack-under-test-is-a-compose-profile.md) La pila completa de pruebas es un perfil del archivo de compose
- [146](0146-the-panel-is-tested-in-a-browser-in-a-container.md) El panel se prueba en un navegador real, en un contenedor, contra la pila de pruebas
- [147](0147-the-interface-is-checked-by-measuring-the-dom.md) La interfaz se comprueba midiendo el DOM, en cuatro anchos
- [148](0148-static-analysis-every-warning-is-an-error.md) Análisis estático: cada advertencia es un error, y una supresión dice por qué
- [149](0149-coverage-is-measured-on-every-run-and-gates-the-money-core.md) La cobertura se mide en cada corrida de las pruebas, y solo el núcleo del dinero tiene umbrales
- [150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md) El CI corre los targets de make del repositorio, y vigila el camino a main
- [151](0151-example-documents-and-mobiles-in-ranges-set-apart.md) Los documentos y los números de celular de ejemplo se mantienen en rangos separados de los de las personas
- [222](0222-the-stack-job-pulls-the-observability-image.md) El trabajo de la pila descarga la imagen de observabilidad en vez de guardarla
- [224](0224-only-mains-runs-write-the-ci-caches.md) Solo las ejecuciones de main escriben las cachés del CI
- [237](0237-the-long-runs-note-the-runners-own-speed.md) Las ejecuciones largas anotan la velocidad propia del runner
- [268](0268-what-the-ci-runs-of-the-measures.md) Lo que el CI corre de las mediciones
- [271](0271-the-code-analysis-runs-on-every-branch.md) El análisis de código corre en cada rama
- [275](0275-the-code-analysis-compiles-the-java-it-reads.md) El análisis de código compila el Java que lee
- [281](0281-the-ci-keeps-each-long-jobs-summary-with-every-run.md) El CI guarda el resumen de cada trabajo largo con cada ejecución
- [285](0285-each-language-is-checked-in-a-browser-of-its-own.md) La comprobación mecánica del panel recorre cada idioma en un navegador propio, a la vez
- [299](0299-the-mechanical-check-resizes-the-window-for-every-width.md) La comprobación mecánica abre cada pantalla una vez y cambia el tamaño de la ventana para cada ancho
- [302](0302-dependabot-proposes-version-updates-once-a-month.md) Dependabot propone las actualizaciones de versión una vez al mes

### Seguridad

- [154](0154-a-threat-model-and-a-test-for-every-control.md) Un modelo de amenazas en el repositorio, y una prueba para cada control
- [160](0160-example-secrets-stop-the-start-outside-the-local-stack.md) Fuera de la pila local, los secretos de ejemplo y las cuentas de usuario de ejemplo detienen el arranque
- [163](0163-security-headers-and-errors-that-tell-nothing-inside.md) Encabezados de seguridad, y errores que no dicen nada del interior
- [164](0164-secrets-and-digests-are-compared-in-constant-time.md) Los secretos, los resúmenes y las firmas se comparan en tiempo constante
- [165](0165-xml-and-answers-are-read-within-limits.md) El XML del riel y del banco, y sus respuestas, se leen dentro de límites
- [166](0166-a-csv-text-that-starts-as-a-formula-is-written-as-text.md) En un CSV, un texto que empieza como una fórmula se escribe como texto
- [167](0167-every-download-is-named-and-typed-in-one-place.md) Cada descarga recibe su nombre y su tipo en un solo lugar
- [168](0168-a-check-fails-on-sql-made-with-a-pasted-value.md) Una comprobación falla ante el SQL armado con un valor pegado
- [169](0169-the-panel-puts-no-html-made-of-data-into-the-page.md) El panel no pone en la página HTML, código ni direcciones hechos con datos
- [173](0173-secrets-the-product-reads-back-are-sealed-by-the-application.md) La aplicación cifra los secretos que el producto vuelve a leer
- [175](0175-personal-data-is-not-encrypted-field-by-field.md) Los datos personales no se cifran campo por campo
- [176](0176-each-service-connects-with-a-role-of-its-own.md) Cada servicio se conecta con un rol propio, y las migraciones corren aparte
- [177](0177-containers-run-without-privileges-on-read-only-file-systems.md) Los contenedores corren sin privilegios, en sistemas de archivos de solo lectura
- [178](0178-the-workers-operations-ask-for-a-token.md) Las operaciones del worker piden un token
- [179](0179-no-log-carries-a-secret-or-a-persons-data.md) Ningún registro lleva un secreto ni los datos de una persona
- [180](0180-documents-and-accounts-leave-masked.md) Los documentos y las cuentas salen enmascarados
- [181](0181-security-events-are-kept-in-a-trail-that-only-grows.md) Los eventos de seguridad se guardan en una bitácora que solo crece
- [182](0182-what-a-finding-breaks-and-how-an-exception-is-kept.md) Lo que un hallazgo hace fallar, y cómo se lleva una excepción
- [183](0183-a-passive-scan-of-the-stack-under-test.md) Un escaneo pasivo de la pila de pruebas
- [184](0184-row-level-security-is-not-in-this-version.md) La seguridad a nivel de fila no está en esta versión
- [239](0239-the-migrations-need-no-superuser.md) Las migraciones no necesitan un superusuario

### Imágenes, el chart y el clúster local

- [10](0010-container-images.md) Imágenes de contenedor: bases ligeras fijadas, construcciones por capas, sin funciones de BuildKit
- [187](0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md) Bases de las imágenes fijadas por digest, parcheadas con una base nueva
- [188](0188-what-each-image-carries-and-what-it-leaves-out.md) Lo que lleva cada imagen, y lo que deja por fuera
- [189](0189-an-inventory-of-components-checked-against-the-licences.md) Un inventario de componentes, cotejado con las licencias
- [190](0190-the-charts-shape-and-what-it-leaves-outside.md) La forma del chart, y lo que deja afuera
- [191](0191-the-migration-is-a-step-of-its-own-in-the-chart.md) La migración es un paso propio en el chart
- [192](0192-the-charts-secrets-by-reference-and-its-example-values-local-only.md) Los secretos del chart, por referencia, y sus valores de ejemplo, solo locales
- [193](0193-the-chart-is-checked-without-a-cluster.md) El chart se comprueba sin un clúster
- [194](0194-the-images-are-signed-and-attested-with-the-first-version.md) Las imágenes se firman y reciben sus atestaciones con la primera versión
- [195](0195-a-local-cluster-on-kind-with-one-node.md) Un clúster local sobre kind, con un nodo
- [196](0196-the-clusters-tools-downloaded-pinned-and-checked.md) Las herramientas del clúster, descargadas en su versión fijada y comprobadas
- [197](0197-the-local-environment-described-in-terraform.md) El entorno local descrito en Terraform
- [198](0198-the-local-state-and-the-example-secrets.md) El estado local y los secretos de ejemplo
- [199](0199-one-postgresql-and-one-kafka-of-the-environments-own.md) Un PostgreSQL y un Kafka propios del entorno
- [200](0200-the-clusters-images-are-loaded-never-pulled.md) Las imágenes del clúster se cargan, nunca se descargan
- [201](0201-an-https-entrance-of-the-environments-own.md) Una entrada por HTTPS propia del entorno
- [202](0202-the-network-policies-are-enforced-and-proven.md) Las políticas de red se hacen cumplir, y se prueban
- [203](0203-the-clusters-commands-and-the-deployment-rehearsal.md) Los comandos del clúster y el ensayo del despliegue
- [219](0219-a-node-of-four-processors-for-the-rehearsal.md) Un nodo de cuatro procesadores para el ensayo
- [221](0221-a-services-heap-takes-half-of-its-containers-memory.md) El heap de un servicio toma la mitad de la memoria de su contenedor
- [238](0238-kafka-over-tls-with-a-user-by-configuration.md) Kafka por TLS y con un usuario, según la configuración
- [265](0265-the-authority-of-kafkas-certificates.md) La autoridad de los certificados de Kafka, por configuración
- [298](0298-ffmpegs-image-is-watched-and-hardened-as-the-others.md) La imagen de FFmpeg se vigila y se blinda como las demás
- [301](0301-the-version-is-one-number-written-by-one-command.md) La versión es un solo número, escrito por un solo comando
- [303](0303-the-inventories-are-attested-by-actions-attest.md) Los inventarios reciben sus atestaciones de actions/attest

### Cambios de versión

- [225](0225-versions-change-blue-green-not-by-percentages.md) Las versiones cambian en la forma azul-verde, no por porcentajes
- [226](0226-argo-rollouts-as-the-controller-of-the-changes.md) Argo Rollouts como el controlador de los cambios de versión
- [227](0227-every-migration-leaves-the-version-before-working.md) Cada migración deja funcionando la versión anterior, y una comprobación lo exige
- [228](0228-what-the-analyses-measure-and-their-thresholds.md) Qué miden los análisis de un cambio, con qué tráfico y con qué umbrales
- [230](0230-the-new-worker-consumes-from-birth.md) El worker de la versión nueva consume desde que nace
- [231](0231-the-api-changes-first-then-the-panel.md) La API cambia primero; el panel, el worker y el simulador, después de que ella quedó en firme
- [233](0233-the-rehearsals-fault-and-its-checks.md) El ensayo de los cambios de versión, sus versiones rotas y sus mordidas
- [234](0234-the-commands-of-the-changes-of-version.md) Los comandos de los cambios de versión, y lo que declara Terraform
- [235](0235-the-ci-rehearses-the-changes-of-version.md) El CI ensaya los cambios de versión en un trabajo propio

### Observabilidad

- [9](0009-telemetry.md) Telemetría con el soporte de Spring Boot para OpenTelemetry, exportada solo cuando corre un colector
- [207](0207-the-model-of-the-signals-names-units-labels-and-a-cap-on-series.md) El modelo de las señales: nombres, unidades, etiquetas y un tope de series
- [208](0208-no-signal-by-organization.md) Ninguna señal por organización
- [209](0209-objectives-their-targets-and-their-windows.md) Los objetivos, sus metas y sus ventanas
- [210](0210-sampling-at-the-collector-and-nothing-spent-with-export-off.md) El muestreo en el colector, y nada gastado con la exportación apagada
- [211](0211-dashboards-as-code.md) Los tableros como código
- [212](0212-alerts-by-the-spending-of-the-budget-and-a-few-by-cause.md) Alertas por el gasto del presupuesto, y unas pocas por causa
- [213](0213-a-rehearsal-of-the-alerts-against-the-real-stack.md) Un ensayo de las alertas contra la pila real
- [214](0214-a-local-test-receiver-for-the-notifications.md) Un receptor de prueba local para las notificaciones
- [215](0215-telemetry-without-personal-data.md) Telemetría sin datos personales
- [216](0216-the-observability-configured-from-the-repository-and-in-the-stack-under-test.md) La observabilidad configurada desde el repositorio, y en la pila de pruebas
- [217](0217-the-observability-inside-the-local-cluster.md) La observabilidad dentro del clúster local, si se pide
- [232](0232-the-signals-name-the-version-that-emits-them.md) Las señales nombran la versión que las emite

### El entorno de la nube

- [240](0240-in-the-cloud-the-same-chart-on-managed-services.md) En la nube, el mismo chart sobre servicios administrados
- [241](0241-the-region-is-ohio.md) La región es Ohio
- [242](0242-a-network-with-one-way-in.md) Una red con una sola entrada
- [243](0243-postgresql-from-rds.md) PostgreSQL de RDS
- [244](0244-kafka-from-msk-at-an-older-version.md) Kafka de MSK, en una versión más antigua
- [245](0245-the-secrets-stay-out-of-the-code-and-the-state.md) Los secretos se quedan fuera del código y del estado
- [246](0246-the-images-come-from-the-accounts-registry.md) Las imágenes vienen del registry de la cuenta de AWS
- [247](0247-the-way-in-is-a-network-load-balancer.md) La vía de entrada es un balanceador de carga de red
- [248](0248-the-observability-in-the-cloud-is-the-same.md) La observabilidad en la nube es la misma
- [249](0249-the-clouds-state-in-a-bucket-of-the-account.md) El estado de la nube, en un bucket de la cuenta de AWS
- [250](0250-the-copies-and-the-goals-of-a-recovery.md) Las copias, y las metas de una recuperación
- [251](0251-two-sizes-by-their-values-alone.md) Dos tamaños, solo por sus valores
- [252](0252-each-identity-may-do-the-least-it-needs.md) Cada identidad puede hacer lo mínimo que necesita
- [253](0253-the-cloud-is-tested-without-an-account.md) La nube se prueba sin una cuenta de AWS
- [254](0254-the-cost-from-the-plan-and-public-prices.md) El costo, a partir del plan y de tarifas públicas
- [255](0255-what-belongs-to-the-account.md) Lo que es de la cuenta de AWS
- [296](0296-in-the-cloud-a-restore-starts-with-no-worker.md) En la nube, una base de datos restaurada arranca sin ningún worker

### Mediciones y caos

- [256](0256-load-with-k6-and-the-core-with-jmh.md) La carga con k6, y el núcleo con JMH
- [257](0257-the-loads-scenarios-and-the-objectives-as-their-thresholds.md) Los escenarios de la carga, y los objetivos como sus umbrales
- [258](0258-the-figures-their-raw-data-and-the-machines-sheet.md) Las cifras, sus datos en bruto y la ficha de la máquina
- [259](0259-the-benchmarks-of-the-core.md) Los benchmarks del núcleo
- [261](0261-a-services-heap-takes-35-percent-of-its-containers-memory.md) El heap de un servicio toma el 35 % de la memoria de su contenedor
- [262](0262-three-brokers-and-the-copies-of-an-event.md) Tres brókeres, y las copias de un evento
- [263](0263-strimzis-operator-runs-the-three-brokers.md) El operador de Strimzi maneja los tres brókeres
- [264](0264-three-nodes-on-request.md) Tres nodos, si se piden
- [266](0266-the-chaos-experiments.md) Los experimentos de caos
- [269](0269-after-the-database-goes-back.md) Qué se hace cuando la base de datos vuelve atrás

### Los datos de demostración y los documentos

- [12](0012-demo-data.md) Datos de demostración sintéticos cargados con un script de SQL idempotente
- [17](0017-demo-data-through-the-api.md) Datos de demostración: las personas por SQL, todo lo que tiene reglas del libro mayor a través de la API
- [20](0020-demo-data-loader-in-a-container.md) Datos de demostración cargados por un script sin dependencias en un contenedor de un solo uso
- [272](0272-a-short-front-page-that-leads-to-its-proofs.md) Una portada corta que lleva a sus evidencias
- [273](0273-diagrams-as-text-generated-where-they-can-be.md) Diagramas como texto, generados donde se puede
- [274](0274-the-documents-pictures-are-checked-in-the-tests-browser.md) Las imágenes de los documentos se comprueban en el navegador de las pruebas
- [276](0276-the-captures-come-from-a-script-that-drives-the-panel.md) Las imágenes del panel salen de un script que maneja el panel
- [277](0277-what-the-repository-keeps-of-the-captures.md) Lo que el repositorio guarda de las imágenes del panel
- [278](0278-lists-that-come-from-the-code.md) Las listas de los documentos que salen del código se escriben con un comando y se comprueban
- [279](0279-the-register-of-decisions-is-checked.md) El libro de las actas de decisión se comprueba, y se indexa por tema
- [282](0282-every-document-has-its-spanish-pair-and-make-lint-keeps-them-together.md) Cada documento tiene su par en español, y make lint mantiene juntos a los dos
- [284](0284-the-demo-data-and-the-captures-in-each-language.md) Los datos de demostración y las imágenes del panel, en cada idioma
- [288](0288-the-reference-examples-are-recorded-calls.md) Los ejemplos de la referencia son llamadas grabadas
- [289](0289-the-api-reference-is-written-from-the-document.md) La referencia de la API se escribe desde el documento, en cada idioma
- [300](0300-the-english-is-written-in-american-spelling.md) El inglés se escribe con la ortografía de Estados Unidos, con un solo nombre para cada cosa
- [304](0304-the-social-preview-is-drawn-by-a-command.md) La vista previa social la dibuja un comando y la comprueba make lint
<!-- /decisions -->

## Por número

<!-- decisions: by number -->
| N.º | Decisión | Estado |
| --- | --- | --- |
| [1](0001-one-repository-three-services.md) | Un repositorio, tres servicios de Java y un panel aparte | Aceptada |
| [2](0002-module-boundaries.md) | Fronteras de los módulos: módulos de Maven ahora, pruebas de arquitectura encima | Aceptada; modificada por 67, 90 y 142 |
| [3](0003-virtual-threads.md) | Hilos virtuales para atender las solicitudes | Aceptada |
| [4](0004-panel-session-same-origin-cookie.md) | Sesiones del panel: una cookie del mismo origen, no tokens en el navegador | Aceptada; modificada por 139 y 158 |
| [5](0005-identifiers.md) | Identificadores: UUID versión 7, asignados por la aplicación | Aceptada; modificada por 103 y 293 |
| [6](0006-plain-sql-migrations.md) | Migraciones de la base de datos en SQL simple, que la API ejecuta al arrancar | Aceptada; modificada por 173, 176 y 191 |
| [7](0007-api-errors-problem-types.md) | Los errores de la API como problemas del RFC 9457 con tipos documentados | Aceptada; modificada por 295 |
| [8](0008-active-organization.md) | Una organización activa por solicitud, elegida por un encabezado | Aceptada |
| [9](0009-telemetry.md) | Telemetría con el soporte de Spring Boot para OpenTelemetry, exportada solo cuando corre un colector | Aceptada; modificada por 210 |
| [10](0010-container-images.md) | Imágenes de contenedor: bases ligeras fijadas, construcciones por capas, sin funciones de BuildKit | Aceptada; modificada por 187 y 188 |
| [11](0011-panel-stack.md) | La pila del panel: React, Tailwind CSS con primitivas de Radix, TanStack Query e i18next | Aceptada |
| [12](0012-demo-data.md) | Datos de demostración sintéticos cargados con un script de SQL idempotente | Reemplazada por 17 |
| [13](0013-explicit-sql-on-the-money-path.md) | SQL explícito en el camino del dinero, Spring Data JPA para los datos administrativos | Aceptada |
| [14](0014-chart-of-accounts-model.md) | Plan de cuentas: cinco clases, cuentas agrupadoras y auxiliares, funciones de sistema, códigos exclusivos | Aceptada |
| [15](0015-wallets-are-ledger-accounts.md) | Las billeteras son cuentas del libro mayor: una por titular y moneda, numeradas con un contador por organización | Aceptada; modificada por 134 |
| [16](0016-starter-chart-with-the-organization.md) | El plan de cuentas inicial se escribe con la organización, y un catálogo versionado actualiza los planes viejos | Aceptada; modificada por 236 |
| [17](0017-demo-data-through-the-api.md) | Datos de demostración: las personas por SQL, todo lo que tiene reglas del libro mayor a través de la API | Reemplazada por 20; reemplaza 12 |
| [18](0018-cursor-pagination.md) | Paginación por cursor y búsqueda por trigramas para las listas largas | Aceptada |
| [19](0019-starter-chart-codes-follow-no-official-catalogue.md) | Los códigos del plan de cuentas inicial no siguen ningún catálogo oficial | Aceptada |
| [20](0020-demo-data-loader-in-a-container.md) | Datos de demostración cargados por un script sin dependencias en un contenedor de un solo uso | Aceptada; reemplaza 17 |
| [21](0021-journal-entry-model.md) | Los asientos: líneas numeradas que cuadran, que la base de datos comprueba y nunca deja cambiar | Aceptada; modificada por 57 |
| [22](0022-balances-and-hot-accounts.md) | Saldos: actualizados directamente donde no pueden quedar en negativo, formados incorporando deltas en lo demás | Aceptada; modificada por 28 y 132 |
| [23](0023-lock-order.md) | Un solo orden de los bloqueos para los asientos, el cierre y la reapertura | Reemplazada por 31 |
| [24](0024-idempotency-by-header-and-fingerprint.md) | Idempotencia por encabezado y huella, guardada con el efecto | Aceptada; modificada por 46, 86, 134 y 156 |
| [25](0025-money-in-integers.md) | El dinero en enteros de la unidad menor, con límites que caben en un número JSON | Aceptada; modificada por 28 y 132 |
| [26](0026-accounts-and-ledger-seams.md) | El módulo de cuentas y el libro mayor se encuentran a través de lo que declara el de cuentas | Aceptada |
| [27](0027-worker-runs-module-jobs.md) | El worker corre los trabajos de fondo de los módulos y no ofrece ninguna API | Reemplazada por 45 |
| [28](0028-holds-set-aside-in-the-balance.md) | Las reservas apartan dinero en el saldo; no son asientos | Aceptada; modifica 22 y 25; modificada por 57 |
| [29](0029-single-partial-capture.md) | Una reserva se captura una vez, toda o una parte, con un asiento que la nombra | Aceptada; modificada por 30, 33 y 57 |
| [30](0030-hold-expiry.md) | Las reservas vencen en su fecha para las capturas; el worker vuelve a dejar disponible el dinero | Aceptada; modifica 29 |
| [31](0031-lock-order-with-holds.md) | Un solo orden de los bloqueos para los asientos, las reservas, el cierre y la reapertura | Reemplazada por 44; reemplaza 23 |
| [32](0032-migration-history-in-public.md) | El historial de las migraciones se queda en el esquema public | Aceptada; modificada por 176 |
| [33](0033-capture-by-the-side-that-lowers.md) | Una captura saca el dinero de la cuenta de la reserva por el lado que la disminuye | Aceptada; modifica 29 |
| [34](0034-the-simulated-rail.md) | El riel de pagos inmediatos es un simulador de este repositorio: lo que es y lo que no es | Aceptada; modificada por 247 y 251 |
| [35](0035-accept-then-credit-on-settlement.md) | Pagos entrantes: aceptar de inmediato, acreditar solo cuando el riel liquida | Aceptada; modificada por 50, 52 y 54 |
| [36](0036-one-effect-per-rail-message.md) | Cada mensaje del riel tiene un solo efecto | Aceptada |
| [37](0037-unapplied-payments.md) | Los pagos sin aplicar esperan en la cuenta 2600 hasta que se devuelven | Aceptada |
| [38](0038-returns-with-a-hold.md) | Una devolución aparta el dinero con una reserva hasta que el riel responde | Aceptada; modificada por 55, 57 y 65 |
| [39](0039-rail-messages.md) | Mensajes del riel con la estructura de ISO 20022, escritos por código propio, y ningún esquema en el repositorio | Aceptada |
| [40](0040-payment-keys-and-holder-documents.md) | Las llaves están en el libro mayor y en el directorio del riel, o en ninguno; los titulares llevan su documento | Aceptada; modificada por 138 y 291 |
| [41](0041-qr-codes.md) | Códigos QR con la estructura del modo presentado por el comercio y un identificador propio del simulador | Aceptada; modificada por 114 |
| [42](0042-signed-rail-messages.md) | Cada mensaje entre el riel y el libro mayor se firma con un secreto compartido, uno por participante | Aceptada; modificada por 174 |
| [43](0043-simulator-state.md) | El simulador guarda su estado en un esquema propio en el PostgreSQL de la pila | Aceptada; modificada por 67, 69, 82 y 176 |
| [44](0044-lock-order-with-payments.md) | Un solo orden de los bloqueos para pagos, devoluciones, asientos, reservas, cierres y reaperturas | Reemplazada por 58; reemplaza 31 |
| [45](0045-worker-assembles-modules.md) | El worker reúne los módulos cuyos puntos de entrada usan sus trabajos | Aceptada; reemplaza 27 |
| [46](0046-idempotent-writes-that-wait-for-the-rail.md) | Las escrituras idempotentes que esperan al riel guardan su respuesta después de la respuesta del riel | Aceptada; modifica 24 |
| [47](0047-panel-and-simulator.md) | El panel llega al simulador por su propio origen y dibuja él mismo los códigos QR | Aceptada; modificada por 190 y 247 |
| [48](0048-system-actor.md) | Lo que no hace ninguna persona lo registra el actor del sistema | Aceptada; modificada por 103 |
| [49](0049-prices-are-versions-in-force-from-an-instant.md) | Las tarifas son versiones vigentes desde un instante, ordenadas frente a los pagos por el bloqueo de tarifas de la organización | Aceptada |
| [50](0050-charges-written-for-good.md) | Lo que se le cobró a un pago se escribe una sola vez, con su base, su porcentaje y su versión, y nunca cambia | Aceptada; modifica 35 |
| [51](0051-charges-in-integers-withholdings-first.md) | Los cargos se calculan en enteros, cada uno redondeado con la mitad hacia arriba, y las retenciones van primero si no caben | Aceptada |
| [52](0052-charges-are-lines-of-the-payment-entry.md) | Los cargos de un pago son líneas de su único asiento | Aceptada; modifica 35 |
| [53](0053-one-account-for-every-withholding.md) | Cada retención se acredita a una sola cuenta, la 2500; su impuesto lo dice el cargo | Aceptada |
| [54](0054-release-schedule-with-holds.md) | El plazo de liberación mantiene aparte el neto de un pago con una reserva que vence en su fecha de liberación | Aceptada; modifica 35 |
| [55](0055-a-return-undoes-the-charges.md) | Una devolución le da al pagador el monto completo y deshace los cargos del pago | Aceptada; modifica 38 |
| [56](0056-the-withholding-summary.md) | El resumen de retenciones reúne lo que necesita un certificado; no es un certificado | Aceptada; modificada por 114 y 180 |
| [57](0057-operations-resolve-their-own-holds-and-entries.md) | Las reservas y los asientos que vienen de una operación solo los resuelve y los deshace su propio módulo | Aceptada; modifica 21, 28, 29 y 38 |
| [58](0058-lock-order-with-prices-and-charges.md) | Un solo orden de los bloqueos para pagos, tarifas, cargos, devoluciones, asientos, reservas, cierre y reapertura | Aceptada; reemplaza 44; modificada por 66 |
| [59](0059-payout-leaves-the-wallet-when-requested.md) | El dinero de una dispersión sale de la billetera cuando se solicita, con un asiento | Aceptada |
| [60](0060-one-entry-per-payout-step.md) | Un asiento por cada paso de una dispersión, y la cuenta 2700 para lo que una billetera cerrada ya no recibe | Aceptada |
| [61](0061-batches-with-a-fixed-file-and-a-cutoff.md) | Lotes de dispersiones: un corte, un tamaño y un archivo que se genera una sola vez | Aceptada; modificada por 72 y 114 |
| [62](0062-files-through-an-outbox-and-a-status-query.md) | Archivos por la bandeja de salida del banco, leída por cursor, y una consulta de estado; no avisos del banco | Aceptada; modificada por 138 |
| [63](0063-the-simulated-bank-day.md) | El día hábil del banco simulado se cierra a mano, y sus resultados dependen solo de los datos | Aceptada |
| [64](0064-each-bank-answer-has-one-effect.md) | Un solo efecto por respuesta del banco: repetida, demorada, perdida, contradictoria, y la devolución antes del pago | Aceptada |
| [65](0065-refunds-are-partial-returns-that-keep-the-charges.md) | Un reembolso, devolución parcial por el riel, conserva los cargos y nunca se mezcla con una devolución completa | Aceptada; modifica 38 |
| [66](0066-lock-order-with-payouts-and-refunds.md) | Un solo orden de los bloqueos para dispersiones, lotes, reembolsos, pagos, tarifas, cargos, devoluciones, asientos, reservas, cierre y reapertura | Aceptada; modifica 58; modificada por 84 |
| [67](0067-the-simulated-bank.md) | El banco simulado vive en el simulador, firmado como el riel, detrás de la interfaz de banco propia del libro mayor | Aceptada; modifica 2 y 43; modificada por 180 |
| [68](0068-payout-destinations-and-limits.md) | Las cuentas de destino copian al titular y nunca cambian; el banco decide sobre un código que no está en su directorio | Aceptada |
| [69](0069-partial-returns-in-the-simulated-rail.md) | El riel simulado liquida varias devoluciones de una transferencia hasta lo que liquidó | Aceptada; modifica 43 |
| [70](0070-transactional-outbox-by-polling.md) | Cada hecho sale por una bandeja de salida transaccional, publicada por sondeo | Aceptada |
| [71](0071-event-catalogue-topics-and-keys.md) | Un tópico por tipo de hecho, con la cuenta como clave, y qué orden se cumple | Aceptada; modificada por 108 |
| [72](0072-a-cut-batches-what-it-sees.md) | Un corte arma un lote con las dispersiones que ve cuando empieza | Aceptada; modifica 61 |
| [73](0073-batch-files-need-the-close-permission.md) | El archivo de un lote se descarga con el permiso que cierra los lotes | Aceptada |
| [74](0074-the-relay-keeps-the-order-of-each-key.md) | El publicador conserva el orden de cada clave: toma cada carril mientras lo publica y marca el prefijo confirmado | Aceptada; modificada por 87, 137, 267 y 292 |
| [75](0075-the-api-does-not-depend-on-kafka.md) | La API no depende de Kafka | Aceptada |
| [76](0076-consumers-with-an-inbox-and-manual-commits.md) | Los consumidores aplican cada evento una vez: una bandeja de entrada en la transacción del efecto, y offsets confirmados a mano | Aceptada; modificada por 260, 267 y 270 |
| [77](0077-retry-topics-and-a-failed-topic.md) | Tópicos de reintentos con esperas que crecen, un tópico de fallidos con el motivo, y una operación para reprocesar | Aceptada |
| [78](0078-fact-topics-never-expire-projections-rebuilt-by-replay.md) | Los tópicos de hechos nunca vencen, y las proyecciones se reconstruyen leyéndolos otra vez | Aceptada; modificada por 108 |
| [79](0079-the-movements-projection.md) | La proyección de movimientos: filas con clave, saldos sumados al leerlos, frescura comprobada contra el libro mayor, y una huella | Aceptada |
| [80](0080-event-schemas-in-the-repository.md) | Los esquemas de los eventos son archivos JSON Schema versionados en el repositorio | Aceptada; modificada por 140 y 142 |
| [81](0081-webhooks.md) | Webhooks: una entrega por evento y destino, con reintentos, firma, rotación inmediata y desactivación tras fallas | Aceptada; modificada por 98, 170 y 173 |
| [82](0082-webhook-test-receiver-in-the-simulator.md) | El receptor de prueba de webhooks vive en el simulador | Aceptada; modifica 43 |
| [83](0083-event-operations-on-the-worker.md) | Las operaciones de los eventos corren en el endpoint de gestión del worker, por medio de make | Aceptada; modificada por 178 |
| [84](0084-lock-order-with-events-and-webhooks.md) | Un solo orden de los bloqueos con la bandeja de salida, la bandeja de entrada y los webhooks | Aceptada; modifica 66; modificada por 99 y 292 |
| [85](0085-consumer-lag-measured-by-the-worker.md) | El atraso de los consumidores lo mide el worker, y la API lo lee de la base de datos | Aceptada; modificada por 114 y 116 |
| [86](0086-replays-without-the-secret.md) | Una repetición idempotente deja por fuera un secreto que se muestra una sola vez | Aceptada; modifica 24 |
| [87](0087-the-relays-producer-never-gives-up-a-send-a-round-waits-for.md) | El productor del publicador nunca abandona un envío mientras una ronda lo espera | Aceptada; modifica 74; modificada por 137 |
| [88](0088-the-rail-settlement-day-and-its-file.md) | El día de liquidación del riel se cierra a mano, y cada cierre le deja a cada participante el archivo de su posición | Aceptada |
| [89](0089-reconcile-the-account-not-the-operations.md) | Conciliar la cuenta de compensación del riel, no una tabla de operaciones | Aceptada |
| [90](0090-settlement-files-through-a-mailbox-one-effect-each.md) | Archivos de liquidación por un buzón leído por cursor, cada uno con un solo efecto, validado entero antes de aplicar nada | Aceptada; modifica 2 |
| [91](0091-the-ledger-side-as-a-third-consumer.md) | El lado del libro mayor en la conciliación es un tercer consumidor del tópico de movimientos | Aceptada; modificada por 114 y 116 |
| [92](0092-matching-as-a-function-of-two-sets.md) | El emparejamiento es una función de dos conjuntos, por elementos, y espera la copia del libro mayor | Aceptada |
| [93](0093-five-types-of-difference-and-how-each-closes.md) | Cinco tipos de diferencia, y cómo se cierra cada uno | Aceptada |
| [94](0094-the-adjusting-entry-and-its-two-accounts.md) | El asiento de ajuste: lo fija la diferencia, en dos cuentas, y un sobrante no es un ingreso | Aceptada |
| [95](0095-two-people-for-every-adjustment.md) | Dos personas para cada ajuste, y la base de datos rechaza que sea una sola | Aceptada |
| [96](0096-the-proof-of-balance.md) | El cuadre de la conciliación, la foto de cada archivo y lo que nada explica | Aceptada |
| [97](0097-differences-the-simulator-puts-on-purpose.md) | Las diferencias que el simulador pone a propósito en un archivo, elegidas solo por los datos | Aceptada |
| [98](0098-the-events-of-reconciliation.md) | Los hechos de la conciliación salen como eventos de un tópico propio, con la cuenta de compensación como clave | Aceptada; modifica 81 |
| [99](0099-lock-order-with-reconciliation.md) | Un solo orden de los bloqueos con la conciliación | Aceptada; modifica 84; modificada por 111 y 280 |
| [100](0100-demo-entries-on-the-clearing-account-put-right.md) | Los asientos manuales de la demostración en la cuenta de compensación del riel se corrigen antes de su primer archivo de liquidación | Aceptada |
| [101](0101-api-tokens-with-a-fingerprint-and-scopes.md) | Tokens de API: un secreto que se guarda como su SHA-256, con alcances, no un estándar de autorización | Aceptada; modificada por 161 |
| [102](0102-what-only-a-person-does.md) | Lo que solo hace una persona | Aceptada; modificada por 181 |
| [103](0103-the-actor-of-what-a-token-does.md) | Lo que hace un token se registra a su nombre, y el tipo viaja en el identificador | Aceptada; modifica 5 y 48 |
| [104](0104-statement-from-the-projection-trial-balance-from-the-ledger.md) | El extracto, desde la proyección; el balance de prueba, desde el libro mayor, en una sola instantánea | Aceptada |
| [105](0105-the-merchant-settlement.md) | La liquidación del comercio: armada con las líneas de la billetera, atada al libro mayor | Aceptada |
| [106](0106-seals-by-membership-not-by-ranges.md) | Sellos por pertenencia, no por rangos | Aceptada |
| [107](0107-the-canonical-form-and-the-chain.md) | Una forma canónica fija, versionada, y una cadena por organización | Aceptada |
| [108](0108-the-seal-as-an-event.md) | Cada sello sale como un evento, con su organización como clave, en un tópico que nunca vence | Aceptada; modifica 71 y 78 |
| [109](0109-what-the-verification-detects.md) | Lo que la verificación detecta, y lo que no | Aceptada |
| [110](0110-the-limits-of-reports.md) | Los límites de los reportes | Aceptada |
| [111](0111-lock-order-with-tokens-and-seals.md) | Un solo orden de los bloqueos con los tokens y los sellos | Aceptada; modifica 99; modificada por 181 |
| [112](0112-the-permission-of-each-operation.md) | El permiso de cada operación, dicho por una anotación y mostrado en el documento OpenAPI | Aceptada; modificada por 113 |
| [113](0113-the-permission-before-the-content.md) | El permiso que declara una operación se comprueba antes de leer su contenido | Aceptada; modifica 112 |
| [114](0114-the-names-of-the-api.md) | Los nombres de la API siguen un solo vocabulario | Aceptada; modifica 41, 56, 61, 85 y 91; modificada por 140 |
| [115](0115-invariants.md) | Invariantes: una lista, comprobada por cada módulo en una instantánea de solo lectura, tres resultados | Aceptada; modificada por 223, 229 y 294 |
| [116](0116-the-health-of-the-system.md) | La salud del sistema: conteos y edades de todo el sistema, medidos por el worker, con estados según umbrales | Aceptada; modifica 85 y 91 |
| [117](0117-the-dashboard.md) | El tablero: tres lecturas, cada cifra del libro mayor o de su proyección, días en la zona horaria de los cortes | Aceptada |
| [118](0118-t-accounts-and-the-trail.md) | Las cuentas T desde la API, y el recorrido de una operación por los orígenes de los asientos | Aceptada |
| [119](0119-the-menu-and-the-shared-components.md) | Un menú por grupos, y componentes compartidos para cada estado, tabla, lista y confirmación | Aceptada; modificada por 205 |
| [120](0120-pages-loaded-by-route.md) | Cada página del panel se carga la primera vez que se visita | Aceptada |
| [121](0121-what-the-invariants-detect.md) | Lo que detectan las invariantes, y lo que no | Aceptada |
| [122](0122-the-customer-funds-indicator.md) | El indicador de fondos de los clientes: lo que se les debe frente al dinero en el riel y en el banco | Aceptada |
| [123](0123-how-the-backend-is-tested.md) | Cómo se prueba el backend, y qué se prueba después | Aceptada |
| [124](0124-a-test-database-of-the-project.md) | Una base de datos de pruebas del proyecto, no contenedores que las pruebas arrancan | Aceptada |
| [125](0125-properties-with-a-harness-of-our-own.md) | Pruebas de propiedades con un pequeño arnés propio | Aceptada |
| [126](0126-what-a-concurrency-test-asserts.md) | Lo que afirma una prueba de concurrencia | Aceptada |
| [127](0127-the-tests-point-of-failure.md) | El punto de falla de las pruebas: una conexión cortada en un paso elegido | Aceptada |
| [128](0128-the-inventory-of-guarantees.md) | El inventario de garantías, y una prueba para cada una | Aceptada |
| [129](0129-two-sizes-of-run-and-the-tests-clock.md) | Dos tamaños de corrida, y el reloj del producto en manos de las pruebas | Aceptada |
| [130](0130-one-test-application.md) | Una sola aplicación de pruebas: la API y los trabajos del worker, con dobles en los puertos | Aceptada |
| [131](0131-the-relays-producer-as-a-seam.md) | El publicador recibe su productor; no lo construye él | Aceptada |
| [132](0132-the-turnover-limit-of-accounts-moved-by-deltas.md) | El límite de los totales acumulados de las cuentas que se mueven por deltas | Aceptada; modifica 22 y 25 |
| [133](0133-text-the-database-cannot-keep.md) | El texto que la base de datos no puede guardar se rechaza en la puerta | Aceptada |
| [134](0134-rules-the-database-takes-over.md) | Reglas que asume la base de datos, y reglas que se quedan en los servicios | Aceptada; modifica 15 y 24 |
| [135](0135-where-the-ledger-takes-its-time-from.md) | De dónde toma la hora el libro mayor | Aceptada |
| [136](0136-old-sessions-are-deleted.md) | Las sesiones se borran una semana después de terminar | Aceptada |
| [137](0137-a-lane-stops-at-an-event-refused-for-good.md) | Un carril de la bandeja de salida se detiene en un evento que Kafka rechaza de forma definitiva | Aceptada; modifica 74 y 87 |
| [138](0138-the-workers-jobs-take-one-item-at-a-time.md) | Los trabajos del worker toman lo que espera de uno en uno | Aceptada; modifica 40 y 62 |
| [139](0139-the-csrf-token-lasts-as-long-as-its-session.md) | El token CSRF dura lo mismo que su sesión | Aceptada; modifica 4; modificada por 159 |
| [140](0140-the-events-say-adjustment.md) | Los eventos dicen «adjustment» antes de que se congelen sus contratos | Aceptada; modifica 80 y 114 |
| [141](0141-a-period-that-does-not-start-before-it-ends-is-refused.md) | Se rechaza un periodo que no empieza antes de terminar | Aceptada |
| [142](0142-contracts-live-in-the-repository-and-are-compared-with-main.md) | Los contratos viven en el repositorio y se comparan con main | Aceptada; modifica 2 y 80 |
| [143](0143-the-full-stack-under-test-is-a-compose-profile.md) | La pila completa de pruebas es un perfil del archivo de compose | Aceptada; modificada por 176, 179, 207, 211, 212, 213, 215 y 216 |
| [144](0144-a-worker-may-run-some-consumers-only.md) | Un worker puede correr solo algunos de los consumidores | Aceptada |
| [145](0145-the-official-iso-20022-schemas-are-downloaded-not-copied.md) | Los esquemas oficiales de ISO 20022 se descargan cuando corre la comprobación, nunca se copian | Aceptada; modificada por 153 |
| [146](0146-the-panel-is-tested-in-a-browser-in-a-container.md) | El panel se prueba en un navegador real, en un contenedor, contra la pila de pruebas | Aceptada |
| [147](0147-the-interface-is-checked-by-measuring-the-dom.md) | La interfaz se comprueba midiendo el DOM, en cuatro anchos | Aceptada |
| [148](0148-static-analysis-every-warning-is-an-error.md) | Análisis estático: cada advertencia es un error, y una supresión dice por qué | Aceptada; modificada por 187, 193, 197, 253, 254, 258, 259, 272, 273, 277, 278 y 279 |
| [149](0149-coverage-is-measured-on-every-run-and-gates-the-money-core.md) | La cobertura se mide en cada corrida de las pruebas, y solo el núcleo del dinero tiene umbrales | Aceptada; modificada por 272 |
| [150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md) | El CI corre los targets de make del repositorio, y vigila el camino a main | Aceptada; modificada por 182, 187, 189, 203, 222, 224, 227, 235, 237, 271, 275, 281 y 302 |
| [151](0151-example-documents-and-mobiles-in-ranges-set-apart.md) | Los documentos y los números de celular de ejemplo se mantienen en rangos separados de los de las personas | Aceptada; modificada por 272 |
| [152](0152-postgresql-19-waits-until-after-the-first-version.md) | PostgreSQL 19 espera hasta después de la primera versión | Aceptada |
| [153](0153-the-official-iso-20022-schemas-are-checked-by-hand.md) | Los mensajes se comprueban a mano contra los esquemas oficiales de ISO 20022 | Aceptada; modifica 145; modificada por 272 |
| [154](0154-a-threat-model-and-a-test-for-every-control.md) | Un modelo de amenazas en el repositorio, y una prueba para cada control | Aceptada |
| [155](0155-failed-sign-ins-wait-longer-each-time.md) | Los inicios de sesión fallidos esperan más cada vez, por cuenta de usuario y por dirección | Aceptada |
| [156](0156-people-join-through-invitations.md) | Las personas entran por invitación, y las creaciones de cuentas de usuario se cuentan por dirección | Aceptada; modifica 24 |
| [157](0157-passwords-long-not-common-and-argon2id.md) | Contraseñas: largas, ninguna de las más comunes, con hash Argon2id | Aceptada |
| [158](0158-host-prefixed-cookies-over-tls.md) | Por TLS, las dos cookies son Secure y llevan el prefijo __Host- | Aceptada; modifica 4 |
| [159](0159-the-csrf-token-is-read-only-from-its-header.md) | El token CSRF se lee solo de su encabezado | Aceptada; modifica 139 |
| [160](0160-example-secrets-stop-the-start-outside-the-local-stack.md) | Fuera de la pila local, los secretos de ejemplo y las cuentas de usuario de ejemplo detienen el arranque | Aceptada; modificada por 173 y 178 |
| [161](0161-requests-are-counted-per-credential-and-per-address.md) | Las solicitudes se cuentan por credencial y por dirección, en cada instancia | Aceptada; modifica 101 |
| [162](0162-requests-have-limits-of-size-and-shape.md) | Las solicitudes tienen límites de tamaño y de forma | Aceptada |
| [163](0163-security-headers-and-errors-that-tell-nothing-inside.md) | Encabezados de seguridad, y errores que no dicen nada del interior | Aceptada |
| [164](0164-secrets-and-digests-are-compared-in-constant-time.md) | Los secretos, los resúmenes y las firmas se comparan en tiempo constante | Aceptada |
| [165](0165-xml-and-answers-are-read-within-limits.md) | El XML del riel y del banco, y sus respuestas, se leen dentro de límites | Aceptada |
| [166](0166-a-csv-text-that-starts-as-a-formula-is-written-as-text.md) | En un CSV, un texto que empieza como una fórmula se escribe como texto | Aceptada |
| [167](0167-every-download-is-named-and-typed-in-one-place.md) | Cada descarga recibe su nombre y su tipo en un solo lugar | Aceptada |
| [168](0168-a-check-fails-on-sql-made-with-a-pasted-value.md) | Una comprobación falla ante el SQL armado con un valor pegado | Aceptada |
| [169](0169-the-panel-puts-no-html-made-of-data-into-the-page.md) | El panel no pone en la página HTML, código ni direcciones hechos con datos | Aceptada |
| [170](0170-webhook-destinations-never-point-inside-a-network.md) | Los destinos del webhook nunca apuntan dentro de una red | Aceptada; modifica 81 |
| [171](0171-a-webhook-signature-is-checked-within-five-minutes.md) | La firma de un webhook se comprueba con un margen de cinco minutos, por detrás o por delante | Aceptada |
| [172](0172-an-unreachable-attempt-tells-nothing-of-why.md) | Un intento que no llegó a su destino no dice nada del porqué | Aceptada |
| [173](0173-secrets-the-product-reads-back-are-sealed-by-the-application.md) | La aplicación cifra los secretos que el producto vuelve a leer | Aceptada; modifica 6, 81 y 160 |
| [174](0174-each-participant-brings-its-own-key-to-the-rail.md) | Cada participante le lleva al riel su propia clave | Aceptada; modifica 42 |
| [175](0175-personal-data-is-not-encrypted-field-by-field.md) | Los datos personales no se cifran campo por campo | Aceptada |
| [176](0176-each-service-connects-with-a-role-of-its-own.md) | Cada servicio se conecta con un rol propio, y las migraciones corren aparte | Aceptada; modifica 6, 32, 43 y 143; modificada por 239 |
| [177](0177-containers-run-without-privileges-on-read-only-file-systems.md) | Los contenedores corren sin privilegios, en sistemas de archivos de solo lectura | Aceptada; modificada por 182, 188 y 216 |
| [178](0178-the-workers-operations-ask-for-a-token.md) | Las operaciones del worker piden un token | Aceptada; modifica 83 y 160 |
| [179](0179-no-log-carries-a-secret-or-a-persons-data.md) | Ningún registro lleva un secreto ni los datos de una persona | Aceptada; modifica 143 |
| [180](0180-documents-and-accounts-leave-masked.md) | Los documentos y las cuentas salen enmascarados | Aceptada; modifica 56 y 67 |
| [181](0181-security-events-are-kept-in-a-trail-that-only-grows.md) | Los eventos de seguridad se guardan en una bitácora que solo crece | Aceptada; modifica 102 y 111 |
| [182](0182-what-a-finding-breaks-and-how-an-exception-is-kept.md) | Lo que un hallazgo hace fallar, y cómo se lleva una excepción | Aceptada; modifica 150 y 177 |
| [183](0183-a-passive-scan-of-the-stack-under-test.md) | Un escaneo pasivo de la pila de pruebas | Aceptada |
| [184](0184-row-level-security-is-not-in-this-version.md) | La seguridad a nivel de fila no está en esta versión | Aceptada |
| [185](0185-a-second-factor-other-providers-and-password-recovery-wait.md) | Un segundo factor, otros proveedores y la recuperación de la contraseña esperan | Aceptada; modificada por 205 y 272 |
| [186](0186-the-systems-health-stays-in-sight-of-every-role.md) | La salud del sistema queda a la vista de cada rol | Aceptada |
| [187](0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md) | Bases de las imágenes fijadas por digest, parcheadas con una base nueva | Aceptada; modifica 10, 148 y 150; modificada por 302 |
| [188](0188-what-each-image-carries-and-what-it-leaves-out.md) | Lo que lleva cada imagen, y lo que deja por fuera | Aceptada; modifica 10 y 177; modificada por 221 |
| [189](0189-an-inventory-of-components-checked-against-the-licences.md) | Un inventario de componentes, cotejado con las licencias | Aceptada; modifica 150 |
| [190](0190-the-charts-shape-and-what-it-leaves-outside.md) | La forma del chart, y lo que deja afuera | Aceptada; modifica 47; modificada por 225 y 238 |
| [191](0191-the-migration-is-a-step-of-its-own-in-the-chart.md) | La migración es un paso propio en el chart | Aceptada; modifica 6 |
| [192](0192-the-charts-secrets-by-reference-and-its-example-values-local-only.md) | Los secretos del chart, por referencia, y sus valores de ejemplo, solo locales | Aceptada |
| [193](0193-the-chart-is-checked-without-a-cluster.md) | El chart se comprueba sin un clúster | Aceptada; modifica 148; modificada por 195, 225 y 226 |
| [194](0194-the-images-are-signed-and-attested-with-the-first-version.md) | Las imágenes se firman y reciben sus atestaciones con la primera versión | Aceptada; modificada por 303 |
| [195](0195-a-local-cluster-on-kind-with-one-node.md) | Un clúster local sobre kind, con un nodo | Aceptada; modifica 193; modificada por 217, 219 y 264 |
| [196](0196-the-clusters-tools-downloaded-pinned-and-checked.md) | Las herramientas del clúster, descargadas en su versión fijada y comprobadas | Aceptada; modificada por 226 y 263 |
| [197](0197-the-local-environment-described-in-terraform.md) | El entorno local descrito en Terraform | Aceptada; modifica 148; modificada por 217, 240 y 253 |
| [198](0198-the-local-state-and-the-example-secrets.md) | El estado local y los secretos de ejemplo | Aceptada; modificada por 240 |
| [199](0199-one-postgresql-and-one-kafka-of-the-environments-own.md) | Un PostgreSQL y un Kafka propios del entorno | Aceptada; modificada por 262, 263 y 266 |
| [200](0200-the-clusters-images-are-loaded-never-pulled.md) | Las imágenes del clúster se cargan, nunca se descargan | Aceptada; modificada por 234 y 264 |
| [201](0201-an-https-entrance-of-the-environments-own.md) | Una entrada por HTTPS propia del entorno | Aceptada; modificada por 247 |
| [202](0202-the-network-policies-are-enforced-and-proven.md) | Las políticas de red se hacen cumplir, y se prueban | Aceptada; modificada por 266 |
| [203](0203-the-clusters-commands-and-the-deployment-rehearsal.md) | Los comandos del clúster y el ensayo del despliegue | Aceptada; modifica 150; modificada por 217, 219, 234 y 268 |
| [204](0204-the-java-services-stay-on-javas-long-term-support-release.md) | Los servicios de Java se quedan en la versión de soporte a largo plazo de Java | Aceptada |
| [205](0205-a-person-changes-their-own-password.md) | Una persona cambia su propia contraseña | Aceptada; modifica 119 y 185 |
| [206](0206-a-refusal-of-the-database-is-answered-for-the-rule-that-refused-it.md) | Un rechazo de la base de datos se responde según la regla que rechazó | Aceptada |
| [207](0207-the-model-of-the-signals-names-units-labels-and-a-cap-on-series.md) | El modelo de las señales: nombres, unidades, etiquetas y un tope de series | Aceptada; modifica 143; modificada por 232 |
| [208](0208-no-signal-by-organization.md) | Ninguna señal por organización | Aceptada |
| [209](0209-objectives-their-targets-and-their-windows.md) | Los objetivos, sus metas y sus ventanas | Aceptada |
| [210](0210-sampling-at-the-collector-and-nothing-spent-with-export-off.md) | El muestreo en el colector, y nada gastado con la exportación apagada | Aceptada; modifica 9 |
| [211](0211-dashboards-as-code.md) | Los tableros como código | Aceptada; modifica 143 |
| [212](0212-alerts-by-the-spending-of-the-budget-and-a-few-by-cause.md) | Alertas por el gasto del presupuesto, y unas pocas por causa | Aceptada; modifica 143 |
| [213](0213-a-rehearsal-of-the-alerts-against-the-real-stack.md) | Un ensayo de las alertas contra la pila real | Aceptada; modifica 143 |
| [214](0214-a-local-test-receiver-for-the-notifications.md) | Un receptor de prueba local para las notificaciones | Aceptada |
| [215](0215-telemetry-without-personal-data.md) | Telemetría sin datos personales | Aceptada; modifica 143 |
| [216](0216-the-observability-configured-from-the-repository-and-in-the-stack-under-test.md) | La observabilidad configurada desde el repositorio, y en la pila de pruebas | Aceptada; modifica 143 y 177 |
| [217](0217-the-observability-inside-the-local-cluster.md) | La observabilidad dentro del clúster local, si se pide | Aceptada; modifica 195, 197 y 203; modificada por 228 y 234 |
| [218](0218-the-panel-and-the-dashboards-read-one-computation-of-health.md) | El panel y los tableros leen un solo cálculo de la salud | Aceptada |
| [219](0219-a-node-of-four-processors-for-the-rehearsal.md) | Un nodo de cuatro procesadores para el ensayo | Aceptada; modifica 195 y 203 |
| [220](0220-a-run-that-leaves-a-mailbox-unread-is-a-failed-run.md) | Una corrida que deja un buzón sin leer es una corrida fallida | Aceptada |
| [221](0221-a-services-heap-takes-half-of-its-containers-memory.md) | El heap de un servicio toma la mitad de la memoria de su contenedor | Aceptada; modifica 188; modificada por 261 |
| [222](0222-the-stack-job-pulls-the-observability-image.md) | El trabajo de la pila descarga la imagen de observabilidad en vez de guardarla | Aceptada; modifica 150 |
| [223](0223-the-stack-under-test-takes-an-abandoned-evaluation-after-a-minute.md) | La pila de pruebas toma una evaluación abandonada de las invariantes después de un minuto | Aceptada; modifica 115 |
| [224](0224-only-mains-runs-write-the-ci-caches.md) | Solo las ejecuciones de main escriben las cachés del CI | Aceptada; modifica 150 |
| [225](0225-versions-change-blue-green-not-by-percentages.md) | Las versiones cambian en la forma azul-verde, no por porcentajes | Aceptada; modifica 190 y 193; modificada por 264 |
| [226](0226-argo-rollouts-as-the-controller-of-the-changes.md) | Argo Rollouts como el controlador de los cambios de versión | Aceptada; modifica 193 y 196 |
| [227](0227-every-migration-leaves-the-version-before-working.md) | Cada migración deja funcionando la versión anterior, y una comprobación lo exige | Aceptada; modifica 150 |
| [228](0228-what-the-analyses-measure-and-their-thresholds.md) | Qué miden los análisis de un cambio, con qué tráfico y con qué umbrales | Aceptada; modifica 217 |
| [229](0229-a-stopping-process-releases-its-claims.md) | Un proceso que se detiene libera las evaluaciones que tomó | Aceptada; modifica 115 |
| [230](0230-the-new-worker-consumes-from-birth.md) | El worker de la versión nueva consume desde que nace | Aceptada |
| [231](0231-the-api-changes-first-then-the-panel.md) | La API cambia primero; el panel, el worker y el simulador, después de que ella quedó en firme | Aceptada |
| [232](0232-the-signals-name-the-version-that-emits-them.md) | Las señales nombran la versión que las emite | Aceptada; modifica 207 |
| [233](0233-the-rehearsals-fault-and-its-checks.md) | El ensayo de los cambios de versión, sus versiones rotas y sus mordidas | Aceptada |
| [234](0234-the-commands-of-the-changes-of-version.md) | Los comandos de los cambios de versión, y lo que declara Terraform | Aceptada; modifica 200, 203 y 217 |
| [235](0235-the-ci-rehearses-the-changes-of-version.md) | El CI ensaya los cambios de versión en un trabajo propio | Aceptada; modifica 150 |
| [236](0236-the-chart-upgrader-runs-every-minute.md) | La actualización de los planes de cuentas corre cada minuto, no solo cuando arranca la API | Aceptada; modifica 16 |
| [237](0237-the-long-runs-note-the-runners-own-speed.md) | Las ejecuciones largas anotan la velocidad propia del runner | Aceptada; modifica 150 |
| [238](0238-kafka-over-tls-with-a-user-by-configuration.md) | Kafka por TLS y con un usuario, según la configuración | Aceptada; modifica 190; modificada por 265 |
| [239](0239-the-migrations-need-no-superuser.md) | Las migraciones no necesitan un superusuario | Aceptada; modifica 176 |
| [240](0240-in-the-cloud-the-same-chart-on-managed-services.md) | En la nube, el mismo chart sobre servicios administrados | Aceptada; modifica 197 y 198 |
| [241](0241-the-region-is-ohio.md) | La región es Ohio | Aceptada |
| [242](0242-a-network-with-one-way-in.md) | Una red con una sola entrada | Aceptada |
| [243](0243-postgresql-from-rds.md) | PostgreSQL de RDS | Aceptada |
| [244](0244-kafka-from-msk-at-an-older-version.md) | Kafka de MSK, en una versión más antigua | Aceptada |
| [245](0245-the-secrets-stay-out-of-the-code-and-the-state.md) | Los secretos se quedan fuera del código y del estado | Aceptada |
| [246](0246-the-images-come-from-the-accounts-registry.md) | Las imágenes vienen del registry de la cuenta de AWS | Aceptada |
| [247](0247-the-way-in-is-a-network-load-balancer.md) | La vía de entrada es un balanceador de carga de red | Aceptada; modifica 34, 47 y 201 |
| [248](0248-the-observability-in-the-cloud-is-the-same.md) | La observabilidad en la nube es la misma | Aceptada |
| [249](0249-the-clouds-state-in-a-bucket-of-the-account.md) | El estado de la nube, en un bucket de la cuenta de AWS | Aceptada |
| [250](0250-the-copies-and-the-goals-of-a-recovery.md) | Las copias, y las metas de una recuperación | Aceptada; modificada por 269 y 296 |
| [251](0251-two-sizes-by-their-values-alone.md) | Dos tamaños, solo por sus valores | Aceptada; modifica 34 |
| [252](0252-each-identity-may-do-the-least-it-needs.md) | Cada identidad puede hacer lo mínimo que necesita | Aceptada |
| [253](0253-the-cloud-is-tested-without-an-account.md) | La nube se prueba sin una cuenta de AWS | Aceptada; modifica 148 y 197 |
| [254](0254-the-cost-from-the-plan-and-public-prices.md) | El costo, a partir del plan y de tarifas públicas | Aceptada; modifica 148 |
| [255](0255-what-belongs-to-the-account.md) | Lo que es de la cuenta de AWS | Aceptada |
| [256](0256-load-with-k6-and-the-core-with-jmh.md) | La carga con k6, y el núcleo con JMH | Aceptada; modificada por 275 |
| [257](0257-the-loads-scenarios-and-the-objectives-as-their-thresholds.md) | Los escenarios de la carga, y los objetivos como sus umbrales | Aceptada |
| [258](0258-the-figures-their-raw-data-and-the-machines-sheet.md) | Las cifras, sus datos en bruto y la ficha de la máquina | Aceptada; modifica 148 |
| [259](0259-the-benchmarks-of-the-core.md) | Los benchmarks del núcleo | Aceptada; modifica 148; modificada por 275 |
| [260](0260-a-reads-events-are-applied-in-one-transaction.md) | Los eventos de una lectura se aplican en una transacción | Aceptada; modifica 76 |
| [261](0261-a-services-heap-takes-35-percent-of-its-containers-memory.md) | El heap de un servicio toma el 35 % de la memoria de su contenedor | Aceptada; modifica 221 |
| [262](0262-three-brokers-and-the-copies-of-an-event.md) | Tres brókeres, y las copias de un evento | Aceptada; modifica 199 |
| [263](0263-strimzis-operator-runs-the-three-brokers.md) | El operador de Strimzi maneja los tres brókeres | Aceptada; modifica 196 y 199 |
| [264](0264-three-nodes-on-request.md) | Tres nodos, si se piden | Aceptada; modifica 195, 200 y 225 |
| [265](0265-the-authority-of-kafkas-certificates.md) | La autoridad de los certificados de Kafka, por configuración | Aceptada; modifica 238 |
| [266](0266-the-chaos-experiments.md) | Los experimentos de caos | Aceptada; modifica 199 y 202 |
| [267](0267-a-stopping-service-ends-what-it-began.md) | Un servicio que se detiene termina lo que empezó con sus eventos | Aceptada; modifica 74 y 76 |
| [268](0268-what-the-ci-runs-of-the-measures.md) | Lo que el CI corre de las mediciones | Aceptada; modifica 203 |
| [269](0269-after-the-database-goes-back.md) | Qué se hace cuando la base de datos vuelve atrás | Aceptada; modifica 250 |
| [270](0270-a-consumer-that-dies-gives-up-its-partitions-after-15-seconds.md) | Un consumidor que muere cede sus particiones a los 15 segundos | Aceptada; modifica 76 |
| [271](0271-the-code-analysis-runs-on-every-branch.md) | El análisis de código corre en cada rama | Aceptada; modifica 150 |
| [272](0272-a-short-front-page-that-leads-to-its-proofs.md) | Una portada corta que lleva a sus evidencias | Aceptada; modifica 148, 149, 151, 153 y 185 |
| [273](0273-diagrams-as-text-generated-where-they-can-be.md) | Diagramas como texto, generados donde se puede | Aceptada; modifica 148 |
| [274](0274-the-documents-pictures-are-checked-in-the-tests-browser.md) | Las imágenes de los documentos se comprueban en el navegador de las pruebas | Aceptada |
| [275](0275-the-code-analysis-compiles-the-java-it-reads.md) | El análisis de código compila el Java que lee | Aceptada; modifica 150, 256 y 259 |
| [276](0276-the-captures-come-from-a-script-that-drives-the-panel.md) | Las imágenes del panel salen de un script que maneja el panel | Aceptada; modificada por 298 |
| [277](0277-what-the-repository-keeps-of-the-captures.md) | Lo que el repositorio guarda de las imágenes del panel | Aceptada; modifica 148 |
| [278](0278-lists-that-come-from-the-code.md) | Las listas de los documentos que salen del código se escriben con un comando y se comprueban | Aceptada; modifica 148 |
| [279](0279-the-register-of-decisions-is-checked.md) | El libro de las actas de decisión se comprueba, y se indexa por tema | Aceptada; modifica 148 |
| [280](0280-reconciliation-locks-in-the-order-each-path-takes.md) | Las filas de la conciliación se bloquean en el orden que toma cada camino, detrás de la fila de la organización | Aceptada; modifica 99 |
| [281](0281-the-ci-keeps-each-long-jobs-summary-with-every-run.md) | El CI guarda el resumen de cada trabajo largo con cada ejecución | Aceptada; modifica 150 |
| [282](0282-every-document-has-its-spanish-pair-and-make-lint-keeps-them-together.md) | Cada documento tiene su par en español, y make lint mantiene juntos a los dos | Aceptada |
| [283](0283-the-panel-speaks-its-readers-language.md) | El panel habla el idioma de quien lo lee, y dice el inglés de la API según su tipo o su forma | Aceptada |
| [284](0284-the-demo-data-and-the-captures-in-each-language.md) | Los datos de demostración y las imágenes del panel, en cada idioma | Aceptada |
| [285](0285-each-language-is-checked-in-a-browser-of-its-own.md) | La comprobación mecánica del panel recorre cada idioma en un navegador propio, a la vez | Aceptada |
| [286](0286-each-record-of-the-api-has-a-schema-of-its-own.md) | Cada record que la API lee o responde tiene su propio esquema en el documento OpenAPI | Aceptada |
| [287](0287-the-api-is-described-beside-its-code.md) | La API se describe junto a su código, y cada operación termina con los mismos cuatro párrafos | Aceptada |
| [288](0288-the-reference-examples-are-recorded-calls.md) | Los ejemplos de la referencia son llamadas grabadas | Aceptada |
| [289](0289-the-api-reference-is-written-from-the-document.md) | La referencia de la API se escribe desde el documento, en cada idioma | Aceptada; modificada por 297 |
| [290](0290-the-catalogue-of-errors-and-the-simulators-routes-come-from-the-code.md) | El catálogo de errores y las rutas de los simuladores salen del código | Aceptada |
| [291](0291-a-retry-that-meets-its-twins-key-answers-it.md) | Un reintento que encuentra la llave que registró su gemelo la responde | Aceptada; modifica 40 |
| [292](0292-the-relay-no-longer-counts-copies.md) | El publicador ya no cuenta las copias que envía | Aceptada; modifica 74 y 84 |
| [293](0293-identifiers-of-one-millisecond-keep-their-order.md) | Los identificadores de un mismo milisegundo conservan el orden en que se hicieron | Aceptada; modifica 5 |
| [294](0294-an-evaluation-releases-only-its-own-claim.md) | Una evaluación solo suelta su propio reclamo, y una organización ocupada no es una que falla | Aceptada; modifica 115 |
| [295](0295-every-answer-says-what-happened.md) | Cada respuesta dice lo que pasó, igual en cada camino | Aceptada; modifica 7 |
| [296](0296-in-the-cloud-a-restore-starts-with-no-worker.md) | En la nube, una base de datos restaurada arranca sin ningún worker | Aceptada; modifica 250 |
| [297](0297-the-document-declares-what-the-api-answers.md) | El documento de la API declara lo que la API responde y lo que rechaza | Aceptada; modifica 289 |
| [298](0298-ffmpegs-image-is-watched-and-hardened-as-the-others.md) | La imagen de FFmpeg se vigila y se blinda como las demás | Aceptada; modifica 276 |
| [299](0299-the-mechanical-check-resizes-the-window-for-every-width.md) | La comprobación mecánica abre cada pantalla una vez y cambia el tamaño de la ventana para cada ancho | Aceptada |
| [300](0300-the-english-is-written-in-american-spelling.md) | El inglés se escribe con la ortografía de Estados Unidos, con un solo nombre para cada cosa | Aceptada |
| [301](0301-the-version-is-one-number-written-by-one-command.md) | La versión es un solo número, escrito por un solo comando | Aceptada |
| [302](0302-dependabot-proposes-version-updates-once-a-month.md) | Dependabot propone las actualizaciones de versión una vez al mes | Aceptada; modifica 150 y 187 |
| [303](0303-the-inventories-are-attested-by-actions-attest.md) | Los inventarios reciben sus atestaciones de actions/attest | Aceptada; modifica 194 |
| [304](0304-the-social-preview-is-drawn-by-a-command.md) | La vista previa social la dibuja un comando y la comprueba make lint | Aceptada |
<!-- /decisions -->
