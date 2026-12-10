# 207. El modelo de las señales: nombres, unidades, etiquetas y un tope de series

[English](../../adr/0207-the-model-of-the-signals-names-units-labels-and-a-cap-on-series.md) <!-- source: sha256 80aeea4b38d9aa6c -->

- Estado: aceptada; modifica [ADR 143](0143-the-full-stack-under-test-is-a-compose-profile.md); modificada por
  [ADR 232](0232-the-signals-name-the-version-that-emits-them.md)
- Fecha: 4 de diciembre de 2026

## Contexto

Los servicios ya emitían muchas señales, cada módulo a través de una clase de métricas propia, además de los
instrumentos de las librerías (ADR 9). Leídas en el código, nombraban 189 instrumentos: 165 del producto (143 de los
servicios del libro mayor, 22 del riel y el banco simulados) y 24 de las librerías (la JVM, el servidor y los clientes
HTTP, JDBC, los pools de conexiones, la plantilla de Kafka, las tareas programadas, los registros). De ellos, 88 eran
contadores, 35 medidores, 16 temporizadores y resúmenes de distribución, y 50 observaciones, cada una un temporizador y
un span; los registros llevaban 74 campos. Nada las leía: ningún tablero, ninguna alerta, y tampoco el panel, cuya
pantalla de salud lee la base de datos. Una prueba leía un contador.

Sus etiquetas se eligieron métrica por métrica, sin una lista escrita, y nada las contaba. Una etiqueta que tomara un
valor por cliente o por pago habría hecho crecer las series sin límite, habría llevado los datos de un cliente al
almacén de quien opera el producto, y solo se habría notado cuando ese almacén se pusiera lento; las llamadas al banco
simulado ya nombraban el identificador de un archivo en su dirección.

Lo que le faltaba a quien opera el producto, para cuatro preguntas:

- **¿Se puede mover dinero?** El temporizador de las solicitudes contaba y sumaba, sin buckets: nada decía cuántas
  se respondían dentro de un tiempo, y nada distinguía las operaciones que mueven dinero.
- **¿Llegan a tiempo los eventos?** Se medían el evento más antiguo de la bandeja de salida y el atraso de cada
  consumidor, no la demora entre un hecho y su efecto.
- **¿Está al día lo que corre por sí solo?** Cada trabajo de fondo escribía su última corrida en la base de datos, y
  solo el panel la juzgaba; ninguna señal lo decía.
- **¿De qué depende el producto, y cómo está?** Se medían los pools, los clientes de Kafka y las llamadas al riel y al
  banco; PostgreSQL, Kafka y el servidor web emiten solo sus registros.

## Opciones consideradas

1. Conservar los nombres y las etiquetas como los eligió cada módulo, y ponerlos por escrito.
2. Un modelo para todas las señales: los nombres y las unidades de OpenTelemetry, una lista cerrada de etiquetas con un
   límite para cada una, una lista de lo que nunca es una etiqueta y un tope de las series, todo comprobado
   contra lo que exporta la pila de pruebas.
3. Nombrar las métricas en el código en la forma propia de Prometheus, con las unidades y los sufijos en los nombres.

## Decisión

La opción 2. El catálogo de señales ([señales](../operations/signals.md)) guarda las listas del modelo.

- **Nombres y unidades.** Un instrumento se nombra con puntos: bajo `ledger.` en los servicios del libro mayor, bajo
  `rail.` y `bank.` en el simulador; los de las librerías conservan sus nombres (`http.server.request.duration`,
  `jvm.*`, `hikaricp.*`, `jdbc.query`, `tasks.scheduled.execution`, `spring.kafka.template`). Su unidad se declara en
  el instrumento, nunca en su nombre: segundos para cada duración (`base-time-unit: seconds`), bytes para los tamaños.
  Prometheus agrega los sufijos. Las observaciones siguen las convenciones semánticas de OpenTelemetry
  (`management.observations.conventions: open-telemetry`).
- **El recurso.** Cada serie lleva `service.name`, `service.namespace`, `service.instance.id` (el nombre de host del
  contenedor o del pod, para que dos réplicas nunca escriban la misma serie) y `deployment.environment.name`.
  Prometheus convierte estos cuatro en etiquetas, y ningún otro atributo del recurso.
- **Etiquetas.** Una etiqueta se permite cuando sus valores salen de una lista cerrada que tiene el código: una
  enumeración, una plantilla de ruta o de dirección, una lista constante de nombres. El catálogo nombra cada etiqueta
  con el mayor número de valores que puede tomar en una métrica. Nunca es una etiqueta: lo que identifique a un
  cliente o algo suyo (ADR 208), es decir, una organización, un usuario, el nombre, el documento, el teléfono o la
  dirección de una persona, una cuenta, una billetera, un pago, un asiento, una llave o una clave de idempotencia; ni
  un monto, una ruta concreta o una dirección completa, texto libre, el mensaje de una excepción o un instante.
- **Buckets** solo donde un objetivo los lee (ADR 209): las solicitudes de las once operaciones que mueven dinero, de
  0,05 s a 5 s, y la demora de la entrega de un evento, de 1 s a 300 s. Los demás temporizadores exportan su conteo, su
  suma y su máximo.
- **Direcciones como plantillas.** Una llamada saliente se hace con su plantilla de dirección y sus valores, para que
  la medición del cliente HTTP nombre la plantilla (`/bank/v1/outbox/{fileId}`), nunca el identificador de un archivo.
- **Un tope de series**: 2.500 a la vez para un proceso, 12.000 para toda la pila de pruebas. Después de una corrida
  completa en la máquina de desarrollo, con el caos incluido, la pila de pruebas había exportado 3.544 series: al final
  seguían 3.502, de seis procesos, y el proceso con más tenía 931. `SignalsTest` las cuenta después de todas las demás
  pruebas de la pila, y falla cuando un proceso o la pila pasan su tope; cuando una etiqueta no está en el catálogo, o
  toma en una métrica más valores de los que el catálogo permite; cuando una métrica exportada no está en el catálogo;
  o cuando una que el catálogo nombra nunca se exportó, salvo que el catálogo diga que aparece solo con su primer
  evento, y entonces el código aun así debe nombrarla.

La opción 1 deja que las series crezcan sin que nadie lo vea. La opción 3 ata el código a un solo almacén y a sus
sufijos.

## Consecuencias

- Una etiqueta que podría crecer con el negocio hace fallar la comprobación de la pila de pruebas antes de llegar al
  almacén de quien opera el producto, y el tope se cumple para cualquier número de organizaciones (ADR 208).
- Un instrumento o una etiqueta nuevos necesitan su fila en el catálogo, o la comprobación falla; una fila cuya señal
  el código ya no emite también la hace fallar.
- Algunos límites del catálogo son estimaciones, para conjuntos que el código no cierra (clases de excepción, códigos
  de estado, los recolectores de la JVM); el catálogo dice cuáles.
- La comprobación cuenta lo que exportó una corrida. Que no encontrara ninguna etiqueta por encima de su límite dice
  que los valores de esa corrida se ajustaron al catálogo, no que ninguna otra corrida pudiera producir más.
