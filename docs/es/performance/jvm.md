# La JVM en su contenedor

[English](../../performance/jvm.md) <!-- source: sha256 01cef934bf5f1827 -->

Lo que enseñó la carga sobre la memoria de los servicios de Java, sobre sus hilos y sobre su recolector de basura, para
quien dimensiona sus contenedores.
[El producto, medido](README.md) dice en qué máquina, cuándo y cómo se midió, y lo que sus cifras no dicen.

<!-- given: 768 MiB; 1,280 MiB; 35 %; 600 requests; 300 requests; 800 a; 20 connections; 1,792 MB; 40 were; 137 -->

## Memoria

Cada servicio tiene 768 MiB, y su heap puede tomar el 35 % de ellos. Bajo carga, el heap es la parte menor de lo que
toma la API. En el escalón más alto que cumplió todos los objetivos:

<!-- figures: jvms -->

| Servicio | Límite | Memoria propia | Heap | Fuera del heap | Pausas en el minuto | p99 | La más larga | Del tiempo |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| API, primera instancia | 768 MiB | 623 MiB | 261 MiB | 237 MiB | 143 | 7 ms | 7,9 ms | 1 % |
| API, segunda instancia | 768 MiB | 618 MiB | 256 MiB | 238 MiB | 147 | 6,6 ms | 7 ms | 1 % |
| Worker de los movimientos | 768 MiB | 507 MiB | 240 MiB | 160 MiB | 81 | 5,1 ms | 5,3 ms | 0,5 % |
| Worker de los webhooks | 768 MiB | 402 MiB | 186 MiB | 160 MiB | 24, 1 de ellas completas | 117,6 ms | 151,2 ms | 0,4 % |
| Worker de la conciliación | 768 MiB | 450 MiB | 186 MiB | 160 MiB | 88 | 5,3 ms | 6,9 ms | 0,4 % |
| Simulador | 768 MiB | 354 MiB | 186 MiB | 131 MiB | 53 | 6,3 ms | 6,5 ms | 0,3 % |

<!-- end figures -->

- **El heap** es lo que la JVM mantiene para los objetos del programa.
- **Fuera del heap** es lo que la JVM cuenta como suyo: las clases que cargó y el código que compiló.
- **El resto, hasta la memoria propia del contenedor**, la JVM no lo cuenta ahí: lo demás que su proceso toma del
  sistema, y la pequeña JVM de su comprobación de salud mientras corre.

La primera instancia de la API, a 600 solicitudes por segundo, dijo lo que había tomado del sistema fuera de su heap (el
seguimiento de la memoria nativa, en la grabación de `make load-profile`, que toma algo para sí y corre en un
contenedor de 1.280 MiB):

<!-- figures: native -->

| Para qué | Cuánto |
| --- | --- |
| Metaspace | 112,9 MiB |
| Code | 93,6 MiB |
| Class | 35,1 MiB |
| Symbol | 27,7 MiB |
| Tracing | 19,6 MiB |
| Shared class space | 14,2 MiB |
| Native Memory Tracking | 11,4 MiB |
| Arena Chunk | 7,6 MiB |

<!-- end figures -->

La lección fue el margen. Con la mitad del contenedor para el heap, como era antes, una instancia de la API ocupaba, a
300 solicitudes por segundo, <!-- figure: before/steps-300 containers[stack-api-2].memoryMiB.own -->731<!-- end --> de sus 768 MiB. Con una grabación de vuelo agregada, a 800 por
segundo, el kernel mató las dos instancias: código de salida 137, que no es un defecto del programa sino un contenedor
que pidió más de lo que se le dio. Un heap que cabe no es un servicio que cabe: lo que la API ocupa fuera de su heap es
la mayor parte de su memoria ([ADR 261](../adr/0261-a-services-heap-takes-35-percent-of-its-containers-memory.md)).

## Hilos virtuales

Cada solicitud corre en un hilo virtual ([ADR 3](../adr/0003-virtual-threads.md)): uno que administra la JVM, y que le
deja el hilo del sistema a otro mientras espera a la base de datos o al riel.

- **No se vio ninguno anclado.** Un hilo virtual que espera sin soltar su hilo del sistema es la trampa conocida. La
  grabación a 600 solicitudes por segundo, con los parámetros por defecto del JDK, anotó <!-- figure: profile/profile pinnedVirtualThreads -->0<!-- end --> de ellos.
- **Los hilos del sistema no crecen con las solicitudes.** La primera instancia de la API tuvo, en la carga sostenida,
  hasta <!-- figure: load/sustained containers[stack-api].processes -->87<!-- end --> de ellos, y a 600 solicitudes por segundo, hasta <!-- figure: load/steps-600 containers[stack-api].processes -->74<!-- end -->.
- **A los pools de conexiones les sobraba poco.** Cada instancia tiene uno de 20 conexiones a la base de datos. A 600
  solicitudes por segundo se vieron <!-- figure: load/steps-600 database.connections.ledger_api.busyMax -->39<!-- end --> de las 40 ocupadas a la vez. Ninguna solicitud esperó una
  conexión más de unos <!-- figure: load/steps-600 signals.pool.acquireMaxSeconds most -->0,217<!-- end --> s, y ninguna desistió (<!-- figure: load/steps-600 signals.pool.timeouts -->0<!-- end --> tiempos límite agotados).

Así que los hilos virtuales no hacen más rápida una operación: hacen baratas sus esperas, y dejan el límite donde está.
[Lo que cedió primero](README.md#lo-que-cedió-primero) está en otro servicio.

## El recolector

En un contenedor con menos de 1.792 MB, la JVM elige su recolector serial, que detiene el programa y recolecta con un
solo hilo. Ese es el que corre aquí, por elección de la propia JVM, y la tabla de arriba dice lo que cuesta:

- **Las recolecciones de la generación joven** llegan varias veces por segundo en la API y tardan unos pocos
  milisegundos cada una: el p99 de las pausas está en la tabla.
- **Una recolección completa** es rara, y es la espera más larga que la JVM le pone en el camino a una solicitud.
  A 600 solicitudes por segundo, la primera instancia de la API tuvo <!-- figure: load/steps-600 collector.stack-api.full -->0<!-- end --> de ellas, y su pausa más larga de
  ese minuto duró <!-- figure: load/steps-600 collector.stack-api.maxMs -->14<!-- end --> ms; la segunda tuvo <!-- figure: load/steps-600 collector.stack-api-2.full -->1<!-- end -->, y la más larga duró <!-- figure: load/steps-600 collector.stack-api-2.maxMs -->214,2<!-- end --> ms.
- **En total**, la API pasó el <!-- figure: load/steps-600 collector.stack-api.shareOfTime percent -->2 %<!-- end --> de ese minuto en pausas.

No se probó otro recolector. Con estas pausas al lado del tiempo de una transferencia, y con la memoria que dejan, las
cifras no pidieron uno.
