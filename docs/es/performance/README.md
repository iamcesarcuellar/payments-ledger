# El producto, medido

[English](../../performance/README.md) <!-- source: sha256 99e8bf301e8ecd41 -->

Cuánto tarda el producto en responder, qué usa y qué cede primero, medido en un portátil con los comandos del final de
esta página, para quien sopesa lo que puede soportar. Son mediciones de esa máquina, en los días en que se tomaron, con
simuladores en lugar del riel y del banco: no dicen nada de otra máquina, ni de un entorno de producción de ningún
tamaño.

`make figures` escribe cada cifra y cada gráfica de esta página a partir de
[los datos que se guardan de las corridas](../../performance/data), y `make lint` falla cuando la página dice una que los datos no dan
([ADR 258](../adr/0258-the-figures-their-raw-data-and-the-machines-sheet.md)).

<!-- given: 100 requests; 100 were; 100 transfers; 99 of; 400 requests; 600 requests; 600 a -->

## En resumen

El <!-- figure: load/machine taken day -->8 de diciembre de 2026<!-- end -->, con el código del commit <!-- figure: load/machine commit commit -->`e897e48`<!-- end -->:

- **Cinco minutos a 100 solicitudes por segundo.** La mitad de las transferencias se respondieron en <!-- figure: load/sustained operations.transfer.p50 -->6,8<!-- end --> ms o menos,
  y 99 de cada 100, en <!-- figure: load/sustained operations.transfer.p99 -->14,9<!-- end --> ms o menos. De las <!-- figure: load/sustained requests.count -->30.005<!-- end --> solicitudes
  que envió la corrida, <!-- figure: load/sustained requests.failed -->0<!-- end --> fallaron.
- **Un minuto en cada escalón.** A 400 solicitudes por segundo el producto cumplió sus cinco objetivos, y 99 de
  cada 100 transferencias tardaron como mucho <!-- figure: load/steps-400 operations.transfer.p99 -->63<!-- end --> ms. A 600 por segundo dejó de cumplir uno: el
  consumidor que escribe los movimientos se quedó atrasado frente a los eventos, y el de la conciliación también pasó
  de cien.
- **Lo primero que cedió fue un hilo**, el de ese consumidor: a 600 por segundo casi nunca se quedó sin eventos por
  aplicar. El disco y los procesadores no se quedaron muy atrás.
- **Después de cada corrida, el dinero estaba completo.** Ningún saldo quedó por debajo de lo que se le permite, cada
  asiento y cada moneda cuadraron, la proyección coincidió con el libro mayor y cada evento tuvo un solo efecto. Eso es
  lo que pusieron a prueba estas corridas; no dice que no pueda pasar nada más.

## La máquina

<!-- figures: machine -->

| Qué | Cuál |
| --- | --- |
| Procesador | Intel(R) Core(TM) i9-14900HX, 24 procesadores lógicos |
| Memoria | 24.030 MiB, 19.078 MiB de ellos disponibles al empezar la carga |
| Disco | 1.006 GiB, ext4, 729 libres |
| Sistema | Ubuntu 24.04.4 LTS, Linux 6.6.87.1-microsoft-standard-WSL2 (WSL 2, una máquina virtual de Windows: su disco es un archivo allí) |
| Docker | Engine 29.1.3, que puede tomar todos los procesadores y toda la memoria |
| Junto al producto | ningún otro contenedor |

<!-- end figures -->

No corrió nada más de este proyecto. k6, que envía la carga, corrió en la misma máquina y tomó su parte de ella: a 600
solicitudes por segundo, <!-- figure: load/steps-600 containers[load].processors.mean -->0,52<!-- end --> procesadores. El día anterior, cuando se midieron el núcleo y la carga sin
[lo que pidieron las cifras](#lo-que-pidieron-las-cifras), había otros <!-- figure: before/machine otherContainers.running -->3<!-- end --> contenedores arriba, inactivos.

El reloj de esa máquina virtual iba lento mientras corría la carga: en la carga sostenida perdió el <!-- figure: load/sustained clock.share percent -->2,9 %<!-- end -->
del tiempo, y el sistema se lo devolvió en <!-- figure: load/sustained clock.jumps -->9<!-- end --> saltos, <!-- figure: load/sustained clock.seconds -->9,1<!-- end --> s en total. Los saltos se descuentan
de las cifras ([ADR 258](../adr/0258-the-figures-their-raw-data-and-the-machines-sheet.md)). Lo demás no: cada tiempo
es más corto en más o menos esa proporción, y cada tasa, más alta en la misma medida.

## Cómo se mide

<!-- given: 300 requests; 20 a -->

- **Lo que recibe la carga** es la pila de pruebas completa (`make test-stack`), sus contenedores y sus límites: dos
  instancias de la API, tres workers, el simulador, PostgreSQL y Kafka, con la observabilidad encendida. Cambian tres
  cosas: la base de datos; la observabilidad, que no guarda ninguna copia de la telemetría antes de su muestreo; y los
  servicios de Java, que escriben cada uno el registro de su recolector de basura. La base de datos es durable, como
  debe serlo la de un libro mayor, así que cada confirmación espera al disco. Como en esa pila, el límite de qué tan
  seguido puede pedir un token, que el producto trae en 300 solicitudes que se recuperan a 20 por segundo, no estorba:
  cuatro tokens envían todas las solicitudes menos los pagos, que van al riel simulado.
- **La carga** sale de k6: por la API, con un token de cada una de cuatro organizaciones de cien billeteras de clientes
  y dos de comercios, y por el riel simulado para los pagos. Una operación empieza cuando le llega su momento, se hayan
  respondido o no las anteriores, y una captura, una vez que se responde su reserva: una respuesta lenta se ve como una
  respuesta lenta. De cada cien, setenta son asientos manuales entre dos billeteras (las transferencias de estas
  cifras), cinco son reservas y cinco sus capturas, cinco son dispersiones, diez son pagos que llegan por el riel
  simulado y cinco son lecturas
  ([ADR 257](../adr/0257-the-loads-scenarios-and-the-objectives-as-their-thresholds.md)).
- **Lo que juzga una corrida** son los propios [objetivos](../operations/objectives.md) del producto, leídos de las
  reglas que evalúa Prometheus.
- **Lo que se comprueba después**, una vez aplicado cada evento: que cada asiento cuadre, y cada moneda; que ningún
  saldo esté por debajo de su límite, y que cada uno sea la suma de sus líneas; que la proyección sea igual a las
  líneas del libro mayor; que cada evento se haya publicado y aplicado, y que dos no cuenten la misma línea; que cada
  asiento manual sea la respuesta guardada con una clave de idempotencia; y las nueve
  [invariantes](../invariants.md) del producto.
- **Lo que deja**, en `target/load`, que git ignora: cada solicitud, con cuándo terminó, cuánto tardó y qué la
  respondió; lo que hicieron cada contenedor y la base de datos, segundo a segundo; y la ficha de la máquina
  (`make machine`). Lo que se guarda en [data](../../performance/data) es el resumen de cada corrida, con el SHA-256 de los archivos más
  grandes de los que salió.

## Los escenarios

<!-- figures: scenarios -->

| Escenario | Solicitudes | Fallidas | Una transferencia: p50 | p95 | p99 | La más lenta | Objetivos cumplidos |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Sostenida | 30.005 | 0 | 6,8 ms | 11,2 ms | 14,9 ms | 59,8 ms | los cinco |
| Pico | 13.247 | 0 | 6,7 ms | 9 ms | 12,8 ms | 49 ms | los cinco |

<!-- end figures -->

Los tiempos son los de un programa cliente, desde que envía su solicitud hasta que tiene la respuesta completa. La
carga sostenida dura cinco minutos; el pico multiplica la suya por cuatro durante medio minuto, y vuelve.

![El pico, segundo a segundo](charts/spike.svg)

## Escalón por escalón, hasta que un objetivo no se cumple

Un minuto en cada escalón, sobre la misma pila, hasta que el producto deja de cumplir uno de sus objetivos.

<!-- figures: steps -->

| Solicitudes por segundo | Solicitudes | Fallidas | Una transferencia: p50 | p95 | p99 | Confirmaciones por segundo | El registro camino al disco | Objetivos cumplidos |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 100 | 6.004 | 0 | 6,7 ms | 9 ms | 11,9 ms | 1.119 | 23 % del tiempo | los cinco |
| 200 | 12.004 | 0 | 9,6 ms | 17,4 ms | 46,2 ms | 2.132 | 56 % del tiempo | los cinco |
| 300 | 18.005 | 0 | 8,9 ms | 12,3 ms | 27,1 ms | 2.971 | 61 % del tiempo | los cinco |
| 400 | 24.006 | 0 | 9,2 ms | 14,3 ms | 63 ms | 3.461 | 68 % del tiempo | los cinco |
| 600 | 36.004 | 0 | 14,4 ms | 57,2 ms | 196,5 ms | 3.870 | 76 % del tiempo | todos menos `event-backlog`: 41,2 % de 99,5 % |

<!-- end figures -->

![Cuánto tardó una transferencia, escalón por escalón](charts/steps.svg)

## Lo que cedió primero

<!-- given: 600 requests -->

**El consumidor que escribe los movimientos.** Quien pide los movimientos de una cuenta los lee de una proyección, y un
solo hilo la escribe, a partir de los eventos del libro mayor. A 600 solicitudes por segundo, ese hilo casi nunca se
queda sin ellos, y los eventos lo esperan: se vieron hasta <!-- figure: load/steps-600 backlogMax.movements-projection -->161<!-- end --> a la vez, cuando el objetivo del producto
cuenta a un consumidor como atrasado desde cien. Iba atrasado, pero no cada vez más: aplicó <!-- figure: load/steps-600 signals.events.consumed.movements-projection.applied -->65.606<!-- end --> eventos
en ese minuto, y el último de ellos <!-- figure: load/steps-600 caughtUpSeconds -->1,2<!-- end --> s después de la carga.

![Los eventos que esperaron a un consumidor, como máximo, escalón por escalón](charts/backlog.svg)

Lo que hizo con su tiempo, según lo vio una grabación de vuelo en una corrida propia a esa tasa (`make load-profile`,
que les da más memoria a los servicios de Java). Son muestras, así que las proporciones son aproximadas:

<!-- figures: consumer -->

| Qué hace el hilo | De su tiempo |
| --- | --- |
| Corre | 30,4 % |
| Espera la respuesta de la base de datos a una sentencia | 29 % |
| Espera a que la base de datos confirme, que es esperar a que el registro llegue al disco | 22,2 % |
| Espera a que Kafka anote hasta dónde ha leído | 9 % |
| Espera un evento | 3,6 % |

<!-- end figures -->

La mayor parte se va en esperar una respuesta tras otra, de la base de datos y de Kafka. Quedaron sin probar una sola
sentencia para los movimientos de toda una lectura y más hilos para el consumidor
([Hoja de ruta](../roadmap.md#límites-conocidos-y-lo-que-los-levantaría)).

**El disco y los procesadores no se quedaron muy atrás.** Una transacción termina cuando el registro de lo que hizo
está en el disco (el WAL de PostgreSQL), y el registro va allí en un viaje a la vez; un viaje se lleva consigo cada
transacción que estaba esperando. A 600 solicitudes por segundo hubo <!-- figure: load/steps-600 database.commitsPerSecond -->3.870<!-- end --> confirmaciones por segundo,
que se fueron en <!-- figure: load/steps-600 database.walSyncsPerSecond -->1.058<!-- end --> viajes de <!-- figure: load/steps-600 database.walSyncMs -->0,72<!-- end --> ms cada uno: durante la mayor parte de cada segundo,
algún viaje iba en camino.

![El tiempo en que el registro de la base de datos iba camino al disco](charts/wal.svg)

Lo que esperaban las sesiones ocupadas de la base de datos en ese escalón:

<!-- figures: waits -->

| Qué espera una sesión ocupada | Del tiempo de las ocupadas |
| --- | --- |
| Nada: corre | 30 % |
| Su programa cliente, en mitad de una transacción (`Client:ClientRead`) | 24,6 % |
| Su turno para escribir el registro, o que otra lo escriba (`LWLock:WALWrite`) | 24,5 % |
| Otra transacción, sobre la misma fila (`Lock:transactionid`) | 5,9 % |
| El disco, para guardar el registro (`IO:WalSync`) | 4,8 % |

<!-- end figures -->

De los <!-- figure: load/machine processor.logical -->24<!-- end --> procesadores que tiene la máquina, los contenedores tomaron <!-- figure: load/steps-600 containers processors -->17,9<!-- end --> entre todos, en
promedio: la base de datos <!-- figure: load/steps-600 containers[stack-database].processors.mean -->6,22<!-- end -->, la observabilidad <!-- figure: load/steps-600 containers[stack-observability].processors.mean -->4,22<!-- end -->, una instancia de la API <!-- figure: load/steps-600 containers[stack-api].processors.mean -->2,27<!-- end -->
y la otra <!-- figure: load/steps-600 containers[stack-api-2].processors.mean -->2,27<!-- end -->.

**La observabilidad es parte de ello.** Es un contenedor junto al producto. A 400 solicitudes por segundo tomó <!-- figure: load/steps-400 containers[stack-observability].processors.mean -->0,35<!-- end -->
procesadores, en promedio. A 600 solicitudes por segundo tomó hasta <!-- figure: load/steps-600 containers[stack-observability].processors.max -->7,8<!-- end --> procesadores a la vez.

**Dentro de la API**, el tiempo del procesador se va sobre todo en lo que transporta una solicitud, y poco en el código
propio del producto. La grabación de la primera instancia de la API, en la misma corrida, tomó muestras de lo que
ejecutaban sus hilos, y cada una cuenta una vez, por el código más interno que hay en ella:

<!-- figures: parts -->

| De quién era el código que corría | De las muestras |
| --- | --- |
| El propio de Spring | 37 % |
| El de la telemetría: las trazas, las métricas y los proxies que observan cada consulta | 23,8 % |
| El de Tomcat, el servidor web | 7,8 % |
| El propio del producto | 7,4 % |
| El del driver de PostgreSQL | 6,6 % |
| El de Hibernate | 5 % |
| Lo que lee y escribe JSON | 4,8 % |
| El del productor de Kafka | 3,2 % |
| El de Spring Security | 2,2 % |
| Cualquier otro | 2,2 % |

<!-- end figures -->

La telemetría es lo que cuesta seguir una operación de punta a punta. Toma tiempo del procesador, que no es lo que
cedió primero, así que se queda como está.

## Las cuentas de alta concurrencia, y por qué no detienen al resto

<!-- given: 200 transfers -->

Las cuentas de sistema de una organización, como la cuenta de compensación del riel y la de los ingresos por
comisiones, participan en casi todas las operaciones. Si cada asiento actualizara su saldo, cada asiento de la
organización esperaría al anterior. Por eso no tienen restricción de saldo, ningún asiento toca su saldo, y un trabajo
de fondo incorpora en él lo que los asientos dejan aparte ([ADR 22](../adr/0022-balances-and-hot-accounts.md)). La
billetera de un cliente no puede quedar por debajo de cero: cada transferencia de esa billetera bloquea su saldo hasta
que se confirma, y esas sí se esperan unas a otras.

![A la izquierda, una billetera, que no puede quedar por debajo de cero: sus asientos pasan uno por uno, cada uno esperando su turno para cambiar el saldo. A la derecha, una cuenta de sistema, como la de los ingresos por comisiones, que no tiene ese límite: cada uno de sus asientos deja un monto, ninguno espera, y un trabajo de fondo suma después los montos al saldo.](../drawings/hot-account.svg)

Las mismas 200 transferencias por segundo durante un minuto, sobre tres conjuntos de cuentas:

<!-- figures: accounts -->

| Las transferencias | Cuántas | p50 | p95 | p99 | La más lenta |
| --- | --- | --- | --- | --- | --- |
| Entre las cien billeteras de clientes de una organización | 12.001 | 7 ms | 14,6 ms | 58,2 ms | 361,1 ms |
| Hacia y desde la cuenta bancaria de dispersiones de la organización, todas | 12.001 | 6,5 ms | 9,1 ms | 19,6 ms | 121,7 ms |
| Hacia y desde la billetera de un cliente, todas | 11.996 | 25,3 ms | 715 ms | 1.090,2 ms | 1.891,2 ms |

<!-- end figures -->

![Las mismas transferencias, sobre cuentas repartidas y sobre cuentas de alta concurrencia](charts/accounts.svg)

Una cuenta de sistema que participa en cada transferencia no cuesta nada que se pueda medir. Una billetera en todas
ellas cuesta lo que dice la tercera fila, la espera en una sola cola: es la medida de lo que pagaría cada organización
si sus propias cuentas se bloquearan como se bloquean las billeteras. Los dos objetivos de las operaciones que mueven
dinero dejan esa fila por fuera.

## Lo que pidieron las cifras

<!-- given: 35 % -->

Tres partes del producto cambiaron por estas mediciones, cada una medida antes y después de la misma forma:

- **Los eventos de una lectura se aplican en una transacción** ([ADR 260](../adr/0260-a-reads-events-are-applied-in-one-transaction.md)).
  Cada consumidor terminaba una transacción por cada evento, y los consumidores fueron lo primero en atrasarse.
- **El heap de un servicio toma el 35 % de su contenedor** ([ADR 261](../adr/0261-a-services-heap-takes-35-percent-of-its-containers-memory.md)).
  Con la mitad, una instancia de la API se acercó a su límite. [La JVM en su contenedor](jvm.md) dice el resto.
- **Un consumidor que muere suelta sus particiones más pronto** ([ADR 270](../adr/0270-a-consumer-that-dies-gives-up-its-partitions-after-15-seconds.md)),
  lo que miden [los experimentos de caos](../operations/chaos.md#consumer).

Las dos primeras, escalón por escalón (antes → después):

<!-- figures: fixes -->

| Solicitudes por segundo | Eventos que esperan a un consumidor, como máximo | La memoria propia de la API, como máximo | El p99 de una transferencia | Confirmaciones por segundo | Objetivos cumplidos |
| --- | --- | --- | --- | --- | --- |
| 100 | 20 → 18 | 621 MiB → 617 MiB | 11 ms → 11,9 ms | 1.210 → 1.119 | los cinco → los cinco |
| 200 | 31 → 31 | 632 MiB → 635 MiB | 18,1 ms → 46,2 ms | 2.320 → 2.132 | los cinco → los cinco |
| 300 | 684 → 21 | 731 MiB → 683 MiB | 162,7 ms → 27,1 ms | 3.313 → 2.971 | todos menos `event-backlog`: 62,5 % de 99,5 % → los cinco |

<!-- end figures -->

Lo que buscaban los dos cambios está en los eventos y en la memoria. Cada uno de estos escalones se corrió una vez antes
de los cambios y otra después. Y en las corridas de antes de los cambios el reloj llevó bien el tiempo, así que una
diferencia entre las dos tan pequeña como [su proporción](#la-máquina) puede deberse solo al reloj.

## Lo que usó cada contenedor

<!-- figures: containers -->

| Contenedor | Procesadores a 100 por segundo | a 400 | Memoria propia | Su límite |
| --- | --- | --- | --- | --- |
| API, primera instancia | 0,39 | 1,56 | 623 MiB | 768 MiB |
| API, segunda instancia | 0,39 | 1,6 | 618 MiB | 768 MiB |
| Worker de los movimientos | 0,17 | 0,5 | 507 MiB | 768 MiB |
| Worker de los webhooks | 0,11 | 0,21 | 402 MiB | 768 MiB |
| Worker de la conciliación | 0,16 | 0,46 | 450 MiB | 768 MiB |
| Simulador | 0,15 | 0,49 | 354 MiB | 768 MiB |
| PostgreSQL | 0,68 | 4,39 | 537 MiB | 2.560 MiB |
| Kafka | 0,15 | 0,52 | 423 MiB | 768 MiB |
| Observabilidad | 0,95 | 0,35 | 1.315 MiB | 2.048 MiB |

<!-- end figures -->

![Lo que cada contenedor tomó de su memoria](charts/memory.svg)

La memoria es la propia de cada contenedor, sin los archivos que leyó, que el kernel guarda mientras hay espacio y luego
devuelve.

## El núcleo, llamada por llamada

Lo que hace una operación dentro del proceso, sin la red, la base de datos ni Kafka, medido con JMH en la misma máquina,
el <!-- figure: benchmarks/results taken day -->7 de diciembre de 2026<!-- end -->, con un hilo salvo donde se diga otra cosa
([ADR 259](../adr/0259-the-benchmarks-of-the-core.md)):

<!-- figures: benchmarks -->

| Qué | Microsegundos | Error | Lo que asigna | Su benchmark |
| --- | --- | --- | --- | --- |
| La huella del token de una solicitud | 0,076 | ± 0,001 | 403 bytes | `digestOfAToken` |
| La huella del cuerpo de una transferencia | 1,27 | ± 0,014 | 4.629 bytes | `fingerprintOfATransfer` |
| Un identificador nuevo | 0,165 | ± 0,002 | 139 bytes | `newIdentifier` |
| Lo mismo, con ocho hilos a la vez | 5,721 | ± 0,152 | 139 bytes | `newIdentifierByEightThreads` |
| El evento de un movimiento, escrito | 0,694 | ± 0,008 | 1.768 bytes | `writeAnEvent` |
| El evento de un movimiento, leído | 2,495 | ± 0,033 | 7.693 bytes | `readAnEvent` |
| Los cargos de un pago | 0,035 | ± 0,001 | 424 bytes | `chargesOfAPayment` |
| Lo mismo, cuando no alcanza a cubrirlos | 0,063 | menos de 0,001 | 424 bytes | `chargesThatDoNotFit` |
| La firma de un mensaje del riel | 0,963 | ± 0,007 | 2.045 bytes | `checkASignature` |
| Un mensaje del riel, leído (pacs.008) | 37,246 | ± 0,362 | 104.966 bytes | `readATransfer` |
| La huella con que se sella un asiento | 0,636 | ± 0,05 | 2.392 bytes | `digestOfAnEntry` |

<!-- end figures -->

![Una llamada de cada paso del núcleo](charts/benchmarks.svg)

Al lado de una transferencia, cuya mediana en la carga sostenida es de <!-- figure: load/sustained operations.transfer.p50 -->6,8<!-- end --> ms, todas son pequeñas: la
aritmética, las huellas y el JSON del núcleo no son lo que espera un programa cliente. Lo más costoso es leer el XML del
riel. Solo los identificadores se midieron también con ocho hilos a la vez: su aleatoriedad sale de una sola fuente,
que los ocho esperan, y aun así cada uno tarda unos pocos microsegundos.

## Lo que no dicen

- **Una máquina, una corrida de cada uno.** Un portátil, bajo la máquina virtual de Windows, cuyo disco es un archivo.
  Otra máquina daría otras cifras.
- **Un libro mayor joven.** `make load` empieza con una base de datos vacía y dura minutos; cada una de sus corridas
  crea sus propias organizaciones. No se midió lo que años de asientos les hacen a las lecturas, a la evaluación de las
  invariantes y a las copias de la base de datos.
- **Nada entre las piezas.** El programa cliente, el producto y los simuladores comparten una máquina: ninguna red suma
  su tiempo.
- **Esta mezcla, y ninguna otra**: cuatro organizaciones, cada una con cien billeteras de clientes y dos billeteras de
  comercios, y las operaciones de arriba. Durante la carga no cambió ninguna tarifa, y ningún lote de dispersiones fue
  al banco.
- **Ninguna comparación** con ningún otro producto, y ningún umbral para el [CI](../testing.md), cuyas máquinas cambian
  de una ejecución a la siguiente: su carga pequeña y su único experimento fallan por su comando o por una comprobación
  del producto después de ellos, nunca por lo que tardó algo
  ([ADR 268](../adr/0268-what-the-ci-runs-of-the-measures.md)).

## Lo que crece con el libro mayor

Lo que sigue crece con los años, o con el tamaño de una organización. Estas corridas duran minutos, así que nada de eso
se midió en el tamaño en el que importaría:

- **Lo que suma un historial cada vez que se lee**: una página de los movimientos de una cuenta, un extracto, un balance
  de prueba, el resumen de retenciones de un comercio y la conciliación de la cuenta de compensación del riel.
- **Lo que lee cada saldo de una organización**: el total de una cuenta agrupadora.
- **Lo que mira un libro mayor entero cada vez que corre**: la búsqueda de lo que aún no está sellado y de las líneas
  que le faltan a la proyección, la verificación de los sellos y la evaluación de las invariantes, que lee el historial
  de una organización en una transacción por cada regla y guarda una parte en memoria.
- **Lo que nunca se borra**: los eventos en Kafka, los sellos y los archivos de la conciliación. La bandeja de entrada
  de los consumidores solo pierde las marcas de una proyección que se reconstruye.
- **Lo que no tiene un tamaño propio**: la respuesta que se guarda un día con cada clave de idempotencia; la bandeja de
  salida, mientras Kafka no está; y lo que espera a incorporarse al saldo de una cuenta de sistema, mientras el worker
  no está.
- **Lo que espera en una sola cola**: las billeteras que una organización crea a la vez, que numera un solo contador;
  los asientos y las reservas de una billetera; los pagos a los comercios de una organización, mientras cambian sus
  tarifas; y, mientras espera la primera respuesta, la conexión a la base de datos de una solicitud enviada dos veces a
  la vez.
- **Lo que se vuelve a consultar, lo más antiguo primero**: los pagos que el riel nunca confirmó. Cada vez que corre,
  ese trabajo de fondo toma un número dado de ellos, y otros tantos que se quedaran sin respuesta para siempre harían
  esperar a los más nuevos.
- **Encontrar una billetera por el nombre de su titular** entre cientos de miles. También distingue las tildes:
  «Gomez» no encuentra «Gómez».

## Mídelo de nuevo

Los comandos están en [su grupo](../commands.md#mídelo), y los de los experimentos de caos, en
[el suyo](../commands.md#rómpelo-a-propósito). Cada corrida de la carga deja lo que vio en `target/load/<run>`;
`make figures KEEP="load target/load/<run>"` guarda una corrida como aquella de la que habla esta página, y escribe la
página. La pila de desarrollo debe estar detenida (`docker compose stop`): una pila a la vez.
