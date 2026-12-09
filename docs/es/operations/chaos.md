# Caos: qué pasa cuando muere una pieza

[English](../../operations/chaos.md) <!-- source: sha256 87843bb6cc71e31a -->

Seis experimentos, para quien quiera saber qué hace el producto cuando muere una de sus piezas. Cada uno hace pasar una
carga de programas cliente por la entrada del [clúster local](cluster.md), le quita una pieza al producto, y mide lo
que vieron esos programas cliente y cuánto tardaron los eventos. Luego, con la carga detenida, comprueba que el dinero
está completo ([ADR 266](../adr/0266-the-chaos-experiments.md)). Cada uno es un comando.

Lo que dice esta página es lo que pasó en una corrida de cada uno, el <!-- figure: chaos/machine taken day -->8 de diciembre de 2026<!-- end -->, en
[la máquina de las otras mediciones](../performance/README.md#la-máquina), con el código del commit <!-- figure: chaos/machine commit commit -->`e897e48`<!-- end -->.
Muestra lo que esas corridas pusieron a prueba, no que no pueda pasar nada más. Sus cifras se escriben a partir de
[los datos que se guardaron de las corridas](../../performance/data), como las de
[la otra página](../performance/README.md).

<!-- given: 40 requests; 25 seconds; 45 seconds; 15 seconds -->

## Lo que encontraron

<!-- figures: experiments -->

| Experimento | Operaciones respondidas | Intentos que fallaron | El tiempo más largo sin ninguna respondida | El evento que más esperó | Se puso al día | Enviados dos veces a Kafka | Encontrados ya aplicados | Qué se rompió |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| [leader](#leader) | 2.854 | ninguno | 0,1 s | 15,2 s | 15,5 s después de la falla | 0 | 0 | nada |
| [brokers](#brokers) | 3.805 | ninguno | 0,1 s | 37,2 s | 37,4 s después de la falla | 4 | 6 | nada |
| [relay](#relay) | 2.283 | 8, el último 0,6 s después de la falla | 0,1 s | 0,3 s | nunca atrasado | 0 | 0 | nada |
| [consumer](#consumer) | 2.285 | ninguno | 0,1 s | 16,8 s | 17,1 s después de la falla | 0 | 0 | nada |
| [database](#database) | 2.813 | 9, el último 0,5 s después de la falla | 3,6 s | 4,4 s | 6,9 s después de la falla | 0 | 0 | nada |
| [drain](#drain) | 9.638 | 12, el último 21,2 s después de la falla | 0,2 s | 1,7 s | nunca atrasado | 0 | 0 | nada |

<!-- end figures -->

En cada uno, una vez detenida la carga y aplicados todos los eventos, se cumplieron
[las comprobaciones que siguen a una carga](../performance/README.md#cómo-se-mide), y dos más: cada programa
cliente había recibido su respuesta, y cada operación que la API había respondido estaba en el libro mayor, una vez; y
cada evento que Kafka había confirmado estaba en Kafka, leído de sus tópicos uno por uno.

Cómo leer la tabla:

- **Operaciones respondidas.** La carga es de 40 solicitudes por segundo, de programas cliente que no saben qué pasó
  con una operación cuando nadie la responde, o cuando el servidor responde con un error propio, y entonces la envían
  otra vez, hasta ocho veces, con la misma clave cuando va a la API.
- **Intentos que fallaron**: las solicitudes que hubo que enviar otra vez.
- **El evento que más esperó**: desde la transacción que registró su hecho hasta que el último de sus consumidores lo
  aplicó.
- **Se puso al día**: cuando se aplicó el último evento que había esperado más de dos segundos.
- **Enviados dos veces a Kafka**: las copias de un evento, después de la primera, que tenían sus tópicos.
  **Encontrados ya aplicados**: las que llegaron a un consumidor cuya bandeja de entrada las tenía, y que las dejó por
  fuera.
- **Los segundos** son los de un reloj que iba un poco lento, como en
  [las otras mediciones](../performance/README.md#la-máquina).

## Dónde corren

Corren en [el clúster local de tres nodos](cluster.md#tres-nodos-si-se-piden) y su Kafka de tres brókeres, en la forma
azul-verde, que levanta `make chaos-up` (del [ADR 262](../adr/0262-three-brokers-and-the-copies-of-an-event.md) al
[ADR 264](../adr/0264-three-nodes-on-request.md)). Una escritura se confirma cuando la tienen dos de los tres brókeres,
así que se puede perder un bróker sin que se pierda con él nada confirmado.

Lo que tomaron los nodos mientras corrían los experimentos:

<!-- figures: nodes -->

| Nodo | Memoria propia, como máximo | Su límite | Procesadores, lo máximo en un experimento |
| --- | --- | --- | --- |
| `control-plane` | 3.544 MiB | 7.424 MiB | 1,12 |
| `worker` | 2.544 MiB | 6.656 MiB | 1,25 |
| `worker2` | 3.969 MiB | 6.656 MiB | 1,51 |

<!-- end figures -->

Una pieza que muere, muere como si el kernel la hubiera matado: su proceso termina en el acto, sin detenerse en orden.
Una pieza que se congela deja de responder y sigue ahí.

## Los experimentos

### leader

**Lo que se espera:** matar el bróker que es líder de una partición no detiene ninguna operación, y no pierde ningún
evento que Kafka confirmó.

Los dos brókeres que copian la primera partición de los movimientos se congelan, para que lo que su líder reciba
mientras tanto quede solo en él. Dos segundos y medio después se mata el líder, y los otros dos siguen.

Las operaciones no lo notaron: la API no espera a Kafka. Los eventos sí: se quedaron en la bandeja de salida desde el
momento en que ningún segundo bróker podía confirmarlos hasta que la partición tuvo otro líder; el que más
esperó, <!-- figure: chaos/leader events.worstAppliedSeconds -->15,2<!-- end --> s. Lo que solo tenía el líder muerto,
Kafka no se lo había confirmado a nadie, así que el publicador todavía lo tenía, y se lo envió al nuevo.

![El experimento leader, segundo a segundo](../performance/charts/chaos-leader.svg)

### brokers

**Lo que se espera:** con un bróker de tres, las operaciones siguen y ningún evento se confirma; todos se confirman
una vez que vuelve un segundo bróker.

Se mata un bróker; mientras vuelve, otro. Los dos se mantienen así durante 25 segundos, con un solo bróker arriba.

Ese bróker no confirmó nada por sí solo, que es lo que debe hacer: una escritura que tomara él solo podría morir
con él. Las operaciones siguieron, y sus eventos esperaron:
el que más esperó tardó <!-- figure: chaos/brokers events.worstAppliedSeconds -->37,2<!-- end --> s en aplicarse. Cuando
el segundo bróker volvió, el publicador los envió todos; Kafka terminó
con <!-- figure: chaos/brokers repeated.extraRecords -->4<!-- end --> copias de más, de eventos que había tomado y no
pudo confirmar a tiempo, y los consumidores aplicaron cada evento una vez.

![El experimento brokers, segundo a segundo](../performance/charts/chaos-brokers.svg)

### relay

**Lo que se espera:** matar una instancia de la API hace fallar solo lo que estaba respondiendo, y sus eventos los
envían las demás.

Se mata una de las dos instancias de la API, y con ella su publicador, que envía los eventos a Kafka. Las solicitudes
que estaba respondiendo, y las que le llegaron hasta que el clúster la sacó de su tráfico, fallaron y se enviaron otra
vez, <!-- figure: chaos/relay clients.failedAttempts -->8<!-- end --> intentos en total. El publicador de la otra
instancia envió todos los eventos: el que más esperó
tardó <!-- figure: chaos/relay events.worstAppliedSeconds -->0,3<!-- end --> s.

![El experimento relay, segundo a segundo](../performance/charts/chaos-relay.svg)

### consumer

**Lo que se espera:** matar el worker retrasa sus eventos hasta que vuelve, y ninguno se aplica dos veces.

Se mata el único worker. Las operaciones no lo notan; sus eventos esperan:
el que más esperó, <!-- figure: chaos/consumer events.worstAppliedSeconds -->16,8<!-- end --> s.

Antes del [ADR 270](../adr/0270-a-consumer-that-dies-gives-up-its-partitions-after-15-seconds.md),
ese esperó <!-- figure: before/consumer events.worstAppliedSeconds -->47,3<!-- end --> s. Un consumidor al que se mata no
avisa que se va, y su grupo le guardó sus particiones hasta que venció su sesión, 45 segundos por defecto, más de lo
que les da el objetivo de [la entrega de los eventos](objectives.md). Ahora son 15 segundos
([ADR 270](../adr/0270-a-consumer-that-dies-gives-up-its-partitions-after-15-seconds.md)).

![El experimento consumer, segundo a segundo](../performance/charts/chaos-consumer.svg)

### database

**Lo que se espera:** matar la base de datos hace fallar las operaciones hasta que vuelve, y ningún reintento de un
programa cliente mueve su dinero dos veces.

Se mata PostgreSQL, y arranca otra vez desde su registro.
Durante <!-- figure: chaos/database clients.gap.seconds -->3,6<!-- end --> s no se respondió ninguna operación; la
mayoría de las solicitudes esperaron a PostgreSQL y se respondieron entonces,
y <!-- figure: chaos/database clients.failedAttempts -->9<!-- end --> intentos fallaron y se enviaron otra vez. Lo que
una operación había confirmado estaba ahí después de la caída, y lo que no, no estaba: el libro mayor tenía las
operaciones que la API había respondido, <!-- figure: chaos/database kept -->2.515<!-- end -->, y ninguna clave movió su
dinero dos veces. Las demás de la tabla son pagos, que responde el riel simulado.

![El experimento database, segundo a segundo](../performance/charts/chaos-database.svg)

### drain

**Lo que se espera:** vaciar un nodo en medio de un cambio de versión deja el servicio sirviendo, y el cambio termina
por sí solo.

Empieza un [cambio de versión](versions.md); cuando la versión nueva está arriba junto a la que sirve, y se está
analizando, se vacía uno de los nodos que corren la API (`kubectl drain`), como cuando su máquina se va a apagar: un
bróker y un controlador de Kafka salen con los pods del producto. El cambio de versión terminó por sí solo. De los
intentos de los programas cliente fallaron <!-- figure: chaos/drain clients.failedAttempts -->12<!-- end -->, todos ellos
pagos enviados al riel simulado. Lo sirve un solo pod, que estaba en ese nodo: nadie respondió en su lugar hasta que
estuvo arriba en otro.

Cuando los pods pedían todo lo que pueden tomar, el nodo no se pudo vaciar. Los dos que quedaban no tenían espacio para
la memoria que pedían los pods de dos versiones: uno que tenía que salir no encontró lugar, y el presupuesto de
interrupciones de la API mantuvo al siguiente donde estaba, como le corresponde. Así que, para vaciar un nodo en medio
de un cambio, los demás necesitan espacio para dos versiones; aquí lo tienen porque los pods piden lo que toman
([ADR 264](../adr/0264-three-nodes-on-request.md)).

![El experimento drain, segundo a segundo](../performance/charts/chaos-drain.svg)

## Si lo notarían

Un experimento que siempre pasa no muestra nada. Por eso se rebaja lo que protege a un evento que Kafka confirmó, una
cosa a la vez, y el experimento que debe notarlo tiene que fallar (`make chaos-bite`):

<!-- figures: bites -->

| Lo que se rebaja | El experimento | Lo que encontró |
| --- | --- | --- |
| Una escritura necesita una copia, no dos | `brokers` | 2.052 eventos se confirmaron con un solo bróker arriba |
| El publicador pide una confirmación, no todas | `leader` | Los eventos todavía esperan tres minutos después de la carga; las comprobaciones del libro mayor: movimientos que difieren de las líneas del libro mayor: 2, eventos que un consumidor nunca aplicó: 4; una invariante falla; 2 eventos que Kafka había confirmado no están en él |

<!-- end figures -->

## Lo que también se buscó

**Las entregas que se repiten cuando una versión se detiene.** [El ensayo de los cambios de versión](versions.md)
contó los eventos entregados dos veces alrededor de cada uno. Se encontraron dos causas, ambas en la forma en que un
servicio se detenía en orden: el publicador abandonaba una ronda que Kafka estaba a punto de confirmar, y un
consumidor al que se despertaba para detenerse perdía la confirmación de lo que acababa de aplicar. Ahora los dos
terminan lo que empezaron ([ADR 267](../adr/0267-a-stopping-service-ends-what-it-began.md)). Un proceso al que se mata
de golpe todavía puede repetir, y para eso está la bandeja de entrada.

Las JVM que murieron aquí murieron por falta de memoria: consulta
[La JVM en su contenedor](../performance/jvm.md#memoria).

## Lo que no dicen

- **Una corrida de cada uno**, en una sola máquina. Los nodos son contenedores de ella, y comparten su disco y su red:
  ninguno se puede perder como se pierde una máquina.
- **Nada de una nube.** Un Kafka administrado y una base de datos administrada fallan y vuelven a su manera.
- **Los tiempos son los de una primera muerte.** Kubernetes espera más antes de volver a arrancar un contenedor que
  acaba de morir, hasta minutos cuando sigue muriendo: de una segunda muerte en pocos minutos se tarda más en volver.
- **La base de datos es una sola.** Cuando no está, nada mueve dinero: aquí no tiene una de respaldo.
- **Tres cosas no se probaron**: un publicador que se cuelga en medio de una ronda hasta que la base de datos lo corta,
  una proyección que se reconstruye mientras dos workers la comparten, y un evento que espera su reintento mientras su
  partición pasa de un worker a otro.

## Córrelos

Los comandos están en [su grupo](../commands.md#rómpelo-a-propósito). Cuánta memoria puede tomar el clúster que
`make chaos-up` deja arriba está en la página [El clúster local](cluster.md#tres-nodos-si-se-piden).

Cada experimento deja lo que vio en `target/chaos/<run>/<experiment>`, cada mordida en `target/chaos/<run>/bite-<bite>`,
y `make chaos-restore` en `target/load/<run>/restore`. El CI corre uno de ellos, pequeño, en un nodo, para ver que el
comando funciona ([ADR 268](../adr/0268-what-the-ci-runs-of-the-measures.md)).
