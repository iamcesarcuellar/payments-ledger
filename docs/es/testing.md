# Pruebas

[English](../testing.md) <!-- source: sha256 7d2335c8b290f0a0 -->

Cómo se prueba y se comprueba el producto, qué puede afirmar cada conjunto de pruebas y cómo se agrega una. Para quien
cambia el código, o quiere saber qué demuestran sus pruebas.

Las pruebas del backend están en `backend/tests`, un módulo de Maven propio que solo construye el perfil `tests`; las
imágenes de los servicios nunca lo compilan (ADR 123). La mayoría maneja la API y corre los trabajos del worker en una
sola JVM, contra una base de datos de pruebas que `make` crea vacía para cada corrida y elimina al final
(ADR 124, 130); las pruebas de la pila completa manejan los servicios reales en contenedores (ADR 143). Maven y el JDK
corren en la imagen fijada del JDK del proyecto, como el usuario del host, con las dependencias guardadas en un
volumen del proyecto: ninguno de ellos toca los datos de la pila de desarrollo.

Las demás comprobaciones también corren en contenedores del proyecto, en un portátil igual que en el CI, salvo los
programas del clúster local (kind, kubectl y Terraform), que corren desde `bin/`.

## Cómo se corren

Cada comando que corre las pruebas está en [Comandos](commands.md#pruébalo), con las palabras de `make help`; las
comprobaciones que pasa un cambio antes de llegar a main están en
[su grupo](commands.md#comprueba-un-cambio-antes-de-que-llegue-a-main). El resto de esta página dice qué cubre cada conjunto.

`make test-stack`, `make test-dashboards`, `make test-alerts`, `make test-cluster`, `make test-versions`,
`make test-web`, `make test-scan`, `make captures`, `make openapi`, `make load`, `make chaos-restore` y `make chaos`
necesitan la pila de desarrollo apagada (`make down`, o `docker compose stop`): una pila a la vez.

`SEED=<number>` repite las elecciones al azar de una corrida; `TEST_ONLY=<class>` corre una clase de pruebas. Cuando
las pruebas han corrido, make imprime el resumen que escribieron: el tamaño y la semilla; cuántas pruebas corrieron
y cómo terminaron, y cuántas de ellas corrió cada conjunto; cuántas propiedades se comprobaron y cuántos casos generó
cada una, válidos e inválidos; y cada escenario de concurrencia con sus hilos, operaciones y rondas. Cuando la corrida
usa la base de datos de pruebas, el resumen da el número de interbloqueos que PostgreSQL contó para ella durante la
corrida; cualquier interbloqueo hace fallar la corrida. El tiempo de cada clase, el más largo primero, está en
`backend/tests/target/test-times.txt`.

## Qué puede afirmar cada conjunto

- Las pruebas de propiedades exploran casos generados al azar y no son exhaustivas.
- Las pruebas de concurrencia muestran que el defecto no apareció en las corridas hechas, no que sea imposible.
- Las pruebas de las garantías muestran que la base de datos rechaza cada violación que se intentó.
- Las pruebas de la pila completa, con su caos, y el ensayo de las alertas muestran lo que pasó en las corridas
  hechas.
- `make test-contracts` muestra que lo publicado no cambió de una forma incompatible que no esté declarada.
- El ensayo del despliegue muestra que el chart se instala y corre en un clúster local de un nodo, con un PostgreSQL
  y un Kafka propios del entorno: no que corra en otra parte, ni cuánta carga aguanta.
- El ensayo de los cambios de versión muestra lo que pasó en sus propias corridas, en un clúster local de un nodo
  con una réplica por servicio, bajo su carga: sus cifras son mediciones de esas corridas, no promesas.
- `make test-previous` muestra que las pruebas de humo de la versión anterior pasan sobre el esquema nuevo: no que
  toda migración futura sea compatible, ni lo que esas pruebas no alcanzan.
- Las cifras de la carga y del caos son mediciones de las corridas de una máquina, nunca de lo que el producto aguanta en
  otra parte; después de ellas, las comprobaciones del dinero muestran lo que esas corridas ejercitaron.
- Las pruebas del entorno de la nube muestran lo que su código le pediría a AWS, no que AWS se lo daría, ni que
  funcionaría: nunca se ha aplicado.

Las pruebas de casos límite muestran el único caso para el que se escribió cada una.

## La base de datos de pruebas

`test-database` es la imagen fijada de PostgreSQL del proyecto, detrás del perfil `test` de compose, con sus datos en
memoria, un límite de memoria, sin reinicio y sin puerto publicado, en una red propia a la que no se une la pila de
desarrollo. El ejecutor de las pruebas, `tests`, solo está en esa red. Antes de la primera prueba, una protección se
niega a seguir a menos que la base de datos se llame `ledger_test` y su servidor diga `ledger.environment = test`;
cada conexión de las pruebas se identifica como `payments-ledger-tests` (ADR 124). Las pruebas la migran como lo
hacen los trabajos de migración, y su aplicación se conecta como un rol de las pruebas que tiene los privilegios de la API
y del worker y ninguno propio, así que el código del producto corre con los privilegios de los servicios; lo que una
prueba prepara o comprueba pasa por el administrador (ADR 176). Los límites de memoria de los dos contenedores están
en `compose.yaml`, y las JVM se dimensionan según ellos. Los datos de la base de datos cuentan dentro de su propio
límite, así que `make test-soak`, cuya corrida guarda muchas más filas, le da uno mayor y más espacio para sus datos.

## Cómo se arman los conjuntos

- **Una sola aplicación** (ADR 130). La API y los trabajos del worker comparten un contexto de Spring. Una prueba
  corre un trabajo del worker cuando lo necesita (`Jobs`), y decide qué responden el riel, el banco y los archivos de
  liquidación (`TestRail`, `TestBank`, `TestSettlementFiles`). Kafka se reemplaza por un emisor que le entrega cada
  evento de la bandeja de salida a los procesadores del propio worker (`TestEvents`).
- **Las pruebas crean sus propios datos** a través de la API (`TestOrg`): una organización, sus miembros, sus
  tokens de API y sus billeteras, con valores que no pueden coincidir con los de otra prueba; las pruebas de las
  garantías y del aislamiento usan un escenario armado una vez por corrida (`Scenario`).
- **El reloj del producto** (ADR 129). Una prueba lo adelanta, lo congela o lo pone en un instante exacto, así que los
  vencimientos, los cortes y los fines de mes se prueban sin esperar. Ninguna prueba duerme un tiempo fijo para pasar;
  las esperas son por una condición, con un límite (`Await`).
- **Semillas** (ADR 125). Una semilla por corrida, una por propiedad derivada de ella y de su nombre, una por
  caso: una falla las imprime, y el contraejemplo se vuelve un caso fijo de su propiedad.
- **Garantías** (ADR 128). El inventario lee cada restricción y cada trigger de la base de datos de pruebas
  ya migrada. Cada garantía tiene al menos un caso que la rompe en una transacción que se deshace después, y que
  comprueba que el rechazo vino de esa garantía y de ninguna otra; también se prueban los valores límite que se
  deben aceptar. Para cada tabla, hay casos que dejan vacía cada columna obligatoria, repiten su clave primaria y
  hacen que cada clave foránea de una sola columna no apunte a nada. La prueba del inventario falla cuando una
  garantía no tiene ningún caso. [guarantees.md](guarantees.md) lista cada garantía con su número de casos.
- **Concurrencia** (ADR 126). Cada ronda suelta sus hilos con una sola compuerta; después de cada ronda, el escenario
  comprueba su resultado y que ninguna respuesta fue un 5xx, salvo que la prueba haya cortado esa conexión
  a propósito, y un interbloqueo hace fallar la ronda.
- **Un punto de falla** (ADR 127). Una solicitud puede pedir que su conexión a la base de datos se corte en una
  sentencia elegida o en su confirmación, como si el proceso hubiera muerto ahí.

## La pila completa de pruebas

`make test-stack` (ADR 143) corre otra vez las imágenes de la pila de desarrollo como otros contenedores, detrás del
perfil `stack` de compose: una base de datos en memoria, un nodo de Kafka con un volumen propio, el simulador, dos
instancias de la API que publican la misma bandeja de salida, tres workers (uno por consumidor de eventos, ADR 144),
el servidor del panel, y un contenedor de observabilidad y un Alertmanager propios, a los que cada servicio exporta su
telemetría (ADR 216). Comparten una red propia, donde responden a los nombres de desarrollo; nada se publica en el
host, cada contenedor tiene un límite de memoria y ninguno se reinicia. Sus fases, en orden:

0. Los parámetros de la observabilidad y las reglas de las alertas, sin pila (`make test-alert-rules`, más abajo).
1. Se construyen las imágenes, y la pila arranca sobre una base de datos vacía, que sus dos trabajos de migración migran
   antes de que arranquen los servicios (ADR 176). Cada contenedor de la pila de pruebas que corre una de las cuatro
   imágenes del proyecto corre exactamente la imagen que construyó esta corrida: la corrida guarda el identificador de
   cada imagen justo después de construirla y compara con él el de cada uno de esos contenedores, al principio y otra
   vez al final, después del caos (`deploy/test/same-images.sh`, ADR 188). `make test-web` hace lo mismo.
2. Los datos de demostración se cargan dos veces; la segunda carga no debe cambiar nada.
3. Los ejemplos de la [Guía de la API](api/README.md) corren contra ella tal como están escritos.
4. Sus pruebas: caminos completos del dinero por el riel y el banco, conciliados, sellados y verificados;
   devoluciones y reembolsos; los eventos de una cuenta en su tópico, en el orden en que se escribieron; una
   proyección reconstruida desde su tópico con la huella que tenía; un evento rechazado a lo largo de sus reintentos
   hasta su tópico de fallidos y reprocesado una vez; los contratos que necesitan la pila (más abajo); las respuestas
   y las fallas simuladas del propio simulador. Entre ellas, la traza de un pago (`TraceTest`, ADR 210): un pago real
   por el riel simulado, una vez cuando el publicador envía su evento enseguida y otra con su carril en espera para
   que un evento posterior salga primero, cada una encontrada en el Tempo de la pila con cada span requerido: la
   solicitud, sus sentencias y la fila de la bandeja de salida, el mensaje del publicador y cada consumidor, cada uno
   hijo del anterior; un exemplar de la medida de las operaciones de dinero que lleva a una traza; y la línea del
   registro del consumidor, en Loki, con el identificador de la traza. Luego cada tablero se comprueba contra la pila
   (más abajo).
5. El caos: bajo carga, se matan Kafka, cada instancia de la API y el worker de cada consumidor, uno a la vez, en
   momentos sacados de la semilla de la corrida, y un publicador se congela más tiempo del que conserva un carril.
   Luego, cada asiento, reserva, dispersión y lote que la API respondió con éxito se debe haber guardado una vez,
   cada evento debe estar en su tópico y ser válido, cada consumidor debe haber aplicado cada evento una vez, y las
   invariantes de cada una de las tres organizaciones de la carga se deben cumplir; una evaluación que un worker
   muerto dejó tomada se vuelve a tomar después de un minuto en la pila de pruebas (ADR 223). El resumen de la
   corrida dice cuánto tardó cada una de esas comprobaciones después de la última falla.
6. `make invariants` sobre todas las organizaciones, y sobre una.
7. El simulador se detiene mientras se le pide al libro mayor que lo use, y se arranca otra vez.
8. Al final, un mensaje que el bróker rechaza detiene su carril hasta que se corrige la causa, y la corrida debe
   haber provocado cada tipo de problema que solo la pila puede provocar. Luego las series (`SignalsTest`, ADR 207):
   lo que los servicios exportan al final de la corrida se mantiene dentro del tope de series por proceso y en total;
   cada etiqueta está en el [catálogo de señales](operations/signals.md) y no toma en una métrica más valores de los
   que el catálogo le permite; cada métrica exportada está en el catálogo; y cada métrica que el catálogo nombra se
   exportó, salvo que el catálogo diga que aparece con su primer evento, y entonces el código todavía la nombra.
9. En los registros de cada servicio se busca cada valor que usó la corrida: los secretos de la pila; los tokens, las
   contraseñas, las cookies y los secretos que se muestran una sola vez, que anotaron sus pruebas; y los documentos y
   las cuentas de su base de datos. Lo mismo con todo lo que los servicios le enviaron al contenedor de
   observabilidad, guardado antes de cualquier muestreo como protobuf de OTLP y buscado como bytes: cada span con sus
   atributos, cada serie con sus etiquetas y cada registro (ADR 215). Un valor encontrado hace fallar la corrida, y se
   nombra por su registro y su línea, o por su archivo y su byte, nunca por sí mismo (ADR 179). No se buscan los
   valores de menos de ocho caracteres ni las palabras comunes: se encontrarían en todas partes. Cada línea que
   escribieron los servicios de Java debe ser un solo objeto JSON cuyos identificadores de traza, cuando los lleva,
   estén completos, y cada línea que escribió un consumidor mientras procesaba un evento los debe llevar (ADR 9).
   `make test-web` termina con la misma comprobación de los registros, después de las pruebas del panel en un
   navegador.

El resumen nombra la semilla de la corrida; `SEED=<number>` repite los tiempos del caos, y `STACK_ONLY=<phase>` corre
una fase para examinarla. La pila se elimina al final, también cuando una fase falla; el registro y el estado de cada
servicio, y la memoria que usó cada contenedor durante el caos, quedan en `backend/tests/target/stack`.

Tres cosas hacen que una corrida difiera de otra. La carga del caos dura lo que dura el caos, así que una máquina más
rápida escribe más historia, y las comprobaciones posteriores tienen más que leer. El corte de las dispersiones queda
donde lo tiene el producto: una corrida que esté en curso a las 15:00 en Bogotá, de lunes a viernes, ve sus
dispersiones cortadas en un lote en ese momento, algo que no espera una prueba que estaba a punto de cortarlas. Y la
huella de la proyección se compara hasta un segundo antes, algo que cruzaría una transacción que tardara más que eso
en confirmarse.

## La observabilidad

Los objetivos, los tableros y las alertas son código ([Observabilidad](operations/observability.md)), y tres comandos
los prueban; `make test-stack` corre los dos primeros entre sus fases.

- `make test-alert-rules` (ADR 212, 216), sin pila y sin red, cada cosa con el programa de su imagen fijada: los
  parámetros del colector, con la copia que agrega la pila de pruebas; los parámetros y las reglas de Prometheus, con
  las ventanas de operación y con las del ensayo; las pruebas de las alertas con series inventadas
  (`deploy/observability/rules-tests/alerts-test.yaml`), en las que cada alerta se dispara cuando su falla está
  presente y se detiene cuando termina, y todas salvo tres alertas de consumo lento también se muestran calladas
  cuando no está; los parámetros de Alertmanager; los de Loki; y los de Tempo, que no tiene una comprobación propia y
  se arranca con ellos: debe responder con su límite de trazas abiertas, sin nada escrito fuera de `/data` y sin
  ningún reporte de su uso.
- `make test-dashboards` (ADR 211) arranca una pila de pruebas, carga los datos de demostración y comprueba cada
  tablero contra ella (`deploy/test/dashboards.mjs`): Grafana sirve cada uno; cada panel de los tableros tiene un
  título, una descripción y una unidad; cada consulta se interpreta en Prometheus, nombra solo métricas, etiquetas y
  valores de una etiqueta que Prometheus tiene, y responde con datos a través de Grafana. Justo después de la carga,
  una serie aparece en la siguiente exportación de su servicio y una serie grabada en la siguiente evaluación de
  Prometheus, así que las consultas se repiten cada cinco segundos hasta que cada una se cumple, por tres minutos como
  mucho. No mira ninguna imagen.
- `make test-alerts` (ADR 213) es el ensayo de las alertas, una fase de la pila de pruebas que solo corre cuando se
  nombra (`deploy/test/alerts.sh`). La pila corre las reglas y las alertas de operación, con las ventanas y los ritmos
  del ensayo ([qué cambia](operations/alerts.md#las-mismas-reglas-en-la-operación-y-en-el-ensayo)). Bajo una carga
  constante de operaciones de dinero (`AlertRehearsalLoadTest`), cuatro rondas provocan fallas con lo que el producto
  ya tiene: el simulador detenido, una invariante rota en la base de datos de la pila, el simulacro de un consumidor y
  el evento de un sello que el tópico rechaza por su tamaño; los tres workers detenidos, y luego arrancados otra vez
  con eventos esperando; la base de datos congelada bajo una oleada de solicitudes; y la base de datos a trompicones.
  Cada alerta que nombra una ronda se debe disparar en siete minutos como mucho y su notificación debe llegar al
  receptor de prueba local; cuando la ronda quita sus fallas, cada una se debe resolver, y su resolución debe llegar
  al receptor, antes de que la siguiente ronda empiece sin ninguna alerta activa y con cada resolución en el receptor
  (Alertmanager notifica una alerta que se dispara otra vez solo después de haber enviado su resolución). Cada alerta
  de `rules/alerts.yaml` se debe haber disparado. La tabla del ensayo, con la falla de cada alerta y sus tiempos, va
  al resumen y queda en `backend/tests/target/stack/alerts.txt`, y `make invariants` pasa después de él, en el
  contenedor del worker, al lado de un worker que acaba de ponerse al día con la carga (ADR 221). La memoria de cada
  contenedor al final de cada ronda y antes y después de `make invariants` queda en
  `backend/tests/target/stack/logs/stats.txt`. Muestra lo que pasó en los ensayos hechos: las notificaciones llegan a
  un receptor en esta máquina, no a una persona.

## El ensayo del despliegue

`make test-cluster` (ADR 203) despliega el producto en un clúster local de Kubernetes desde cero y lo vuelve a quitar,
como lo hace el CI en cada cambio ([El clúster local](operations/cluster.md)). Construye las imágenes como lo hace `make up`,
levanta el entorno con el propio comando de `make cluster-up` (el clúster, las imágenes cargadas en su nodo, Terraform
aplicado, cada carga de trabajo esperada según sus sondas), y luego comprueba, y cada comprobación corre aunque haya
fallado una anterior:

1. `order`: los dos trabajos de migración terminaron antes de que se creara el primer pod de un servicio.
2. `workloads`: cada carga de trabajo lista según sus sondas, y ninguna reiniciada: las sondas le dan a cada servicio
   el tiempo que necesita para arrancar, y el worker no necesita nada de la API al arrancar (aquí arrancan juntos, una
   vez terminadas las migraciones); cada contenedor con sus límites, sin root, sin capacidades, sin escalamiento, con
   la raíz de solo lectura, seccomp y sin token de cuenta de servicio, cada servicio con sus sondas; cada pod del nodo
   limitado a 512 procesos, como compose limita cada contenedor; el namespace solo admite pods restringidos, y rechaza
   uno privilegiado.
3. `roles`: cada servicio se conecta a la base de datos con su propio rol, y ninguno con el de otro.
4. `replicas`: las dos réplicas de la proyección de movimientos son miembros de un mismo grupo de consumidores,
   y Kafka reparte entre ellas las particiones de sus tópicos, sin ninguna ociosa, tal como la propia herramienta de
   Kafka describe el grupo.
5. `demo`: `make demo ON=cluster` dos veces, a través de la entrada; la segunda carga no cambia nada.
6. `invariants`: `make invariants ON=cluster`, con cada invariante de cada organización cumpliéndose, y ninguna sin
   evaluar.
7. `guide`: los ejemplos de la [Guía de la API](api/README.md), tal como están escritos, contra la entrada por HTTPS.
8. `https`: como un navegador en la máquina, a través de la entrada: transporte estricto en el panel y en la API, las
   dos cookies Secure con el prefijo `__Host-`, nada de HTTP plano, el reenvío propio del panel hacia la API del
   simulador y hacia las rutas de la API (su resolver, y cada Service por su nombre completo; esto último por un
   puerto que reenvía kubectl, ya que la entrada envía esas rutas directamente a la API), y el inicio de sesión
   anotado desde la dirección de la máquina, sin que viaje un `X-Forwarded-For` falsificado (el proxy en el que confía
   la API).
9. `telemetry`, con `CLUSTER_OBSERVABILITY=on`, como la corre el CI (ADR 217): la observabilidad dentro del clúster
   recibió la traza completa de un movimiento (la solicitud a la API, el mensaje del publicador y el consumidor, desde
   la API y el worker) y las señales de cada objetivo (los buckets de latencia de las operaciones de dinero, la demora
   de las entregas, los estados de los trabajos, los cinco objetivos grabados). Si no, la comprobación dice que se
   omitió.
10. `secrets`: ningún objeto del namespace que no sea un Secret (manifiestos, ConfigMaps, los entornos de los
    contenedores), ni el release que guarda Helm, lleva el valor de un secreto.
11. `policies`: las políticas de red se hacen cumplir. Un pod que no es del producto llega a la entrada, pero ni a
    PostgreSQL, ni a Kafka ni a la API; uno con las etiquetas del worker llega a PostgreSQL, a Kafka y al simulador,
    pero ni a la API ni a una dirección privada en los puertos de los webhooks. Con la observabilidad encendida,
    el del worker llega al puerto OTLP del colector y el de afuera no.
12. `guard`: el mismo chart y las mismas imágenes, con los secretos de ejemplo bajo un Secret de otro nombre y un
    entorno que no es local, nunca quedan listos, y cada uno dice por qué (ADR 160).
13. `budgets`: los presupuestos de interrupciones se cumplen. De los dos pods de la API, uno se desaloja, como lo
    desaloja el vaciado de un nodo, y el desalojo del otro se rechaza mientras el primero no está.
14. `kills`: se mata a la vez un pod de cada carga de trabajo; cada uno vuelve por sí solo, la guía corre otra vez a
    través de ellos, y cada invariante se cumple, con la proyección de movimientos igual al libro mayor: las réplicas
    del worker no aplicaron ningún evento dos veces.
15. `chaos`: el [experimento de caos](operations/chaos.md) que mata una instancia de la API, con una carga pequeña a
    través de la entrada: que su comando corre, y que el dinero y los eventos están completos después de él (ADR 268).
16. `logs`: los registros de cada carga de trabajo, guardados en los reportes, no llevan ninguno de los valores
    que usó la corrida (ADR 179).

Al final, también cuando una comprobación falló o la corrida se interrumpió, `down` destruye todo con el comando de
`make cluster-down` y comprueba que no quede nada del clúster: ningún contenedor, red, volumen ni contexto, las redes
y los volúmenes de Docker como estaban, nada escrito en la carpeta personal de la máquina. El resumen está en
`backend/tests/target/cluster-summary.txt`; el reporte de cada comprobación y el registro de cada carga de trabajo, en
`backend/tests/target/cluster`, y, cuando una comprobación falló, los registros de containerd y de kubelet del propio
nodo, en su carpeta `node`. `sh deploy/test/cluster.sh check <check>...` corre algunas comprobaciones contra un
clúster que está arriba, sin subirlo ni bajarlo.

Cada una de estas piezas, quitada sola, hace fallar el ensayo, que dice dónde:

| Lo que se quita | Lo detecta |
| --- | --- |
| Las migraciones como hooks antes de los servicios | `up`: la migración del simulador falla, con los roles del libro mayor aún sin preparar, y el trabajo se nombra con sus últimas líneas; `order`, en un clúster levantado de esa forma |
| La referencia a un secreto (en su lugar, la contraseña de la base de datos de la API escrita en su manifiesto) | `secrets`: el valor encontrado en el Deployment, su ReplicaSet, sus pods y el release de Helm |
| Una sonda de preparación | `workloads`: los contenedores sin ella, nombrados |
| La regla de red que deja que la API llegue a la base de datos | `up`: la API no se queda arriba; su conexión a la base de datos excedió el tiempo límite |
| La carga de una imagen en el nodo | `up`: el pod que no puede arrancar, nombrado con su imagen, en segundos |
| La eliminación de la red del clúster | `down`: la red que dejó el clúster, nombrada |

## Los cambios de versión

`make test-versions` (ADR 233) ensaya los cambios de versión de la forma azul-verde
([Cambios de versión](operations/versions.md)) en un clúster local, desde cero hasta no dejar nada. Construye las imágenes como
lo hace `make up` y las versiones del ensayo (`deploy/test/versions`: la imagen de la API de esta máquina con un
agente que trae una falla que solo el entorno local deja encender, y una migración propia), levanta el clúster en la
forma azul-verde con las ventanas cortas de los análisis, carga los datos de demostración y arranca, hasta el final,
una carga constante de operaciones que mueven dinero a través de la entrada. `policies` comprueba primero que solo el
controlador de Argo Rollouts llega al Prometheus de la observabilidad. Luego, un cambio por caso, cada uno con sus
comprobaciones:

- (a) una versión buena con una migración que solo amplía el esquema. `a-switch`: el cambio quedó en firme, los dos
  análisis pasaron y cada servicio pasó a la versión nueva. `a-panel`: con la API ya en la versión nueva y el panel
  todavía no, una sesión abierta por el panel de la versión anterior lee a través de él cada lectura publicada sin un
  parámetro en su ruta, que ahora responde la API nueva, como antes, y escribe una vez. `a-single`: mientras tanto,
  `make projection-rebuild ON=cluster` se niega a correr. `a-requests`: ninguna operación de la carga falló.
  `a-schema`: desde la migración hasta el paso a la versión nueva, la versión anterior le respondió a la entrada sobre
  el esquema nuevo sin ningún error del servidor.
- (b) una versión cuyas operaciones tardan un segundo cada una. `b-change`: el análisis previo falló por la latencia
  del dinero, y la versión anterior sirve. `b-entrance`: la API rota no respondió ninguna solicitud de la entrada,
  según lo que anotaron los pods de cada versión. `b-requests`: ninguna operación de la carga falló. `b-worker`: lo
  que aplicó el worker de la versión rota mientras vivió, al lado del que sirve (ADR 230), y que ya no estaba después
  de que se deshizo el cambio.
- (c) una versión que responde 503 a cada POST a través de la entrada, y bien a los de las propias comprobaciones.
  `c-change`: el análisis previo pasó, el tráfico pasó a la versión nueva, el análisis posterior falló, y el
  tráfico volvió por sí solo. `c-detection`: cuánto tardó en notarse y en volver el tráfico, cuántas operaciones de
  la carga fallaron mientras tanto, y ninguna antes ni después (el comando mira cada 2 s, así que el tiempo en que
  sirvió la versión rota se toma 3 s más ancho en cada extremo).

Después de cada caso, con la carga en pausa: `standstill` (nada de lo que envió sigue en camino), `invariants` (cada
invariante de cada organización, con la proyección de movimientos igual al libro mayor línea por línea) y `events`
(ningún evento en la bandeja de salida ni atrasado en un grupo, ninguno puesto a un lado, y, por worker y por versión,
cuántos aplicó cada uno y cuántos encontró ya aplicados: ninguno dos veces). Lo que pusieron en marcha las últimas
operaciones de la carga sigue unos segundos después de su pausa, como las respuestas del banco a un lote de
dispersiones: `events` consulta la bandeja de salida hasta que está vacía, y luego Kafka hasta que cada grupo se pone
al día, un minuto como mucho cada vez. La memoria del nodo se muestrea durante cada cambio, y las series del producto
durante el caso (a). Al final, también cuando una comprobación falló, `down` destruye todo y comprueba que no quede
nada.

`VERSIONS_CASES` nombra los casos (`a b c` si no se nombran; el CI corre `b`, ADR 235). En un clúster que está arriba
en la forma azul-verde con las ventanas del ensayo, `VERSIONS_CASE=a|b|c` corre un caso con una carga propia y deja el
clúster como lo encontró; `VERSIONS_HALFWAY=migration|controller|image` corre un cambio que no puede seguir (su
migración falla, el controlador no está, falta una de sus imágenes) y exige que termine con 2, que diga qué pasó y que
deje sirviendo a la versión anterior con su esquema como estaba. El resumen está en
`backend/tests/target/versions-summary.txt`, y el reporte de cada comprobación y la salida de cada cambio, en
`backend/tests/target/versions`.

Cada defensa, quitada sola con `VERSIONS_BITE`, hace fallar su comprobación:

| Lo que se quita | Lo detecta |
| --- | --- |
| El análisis previo (`no-before`) | `b-change`: la versión rota tomó el tráfico; `b-entrance`: le respondió a la entrada |
| El análisis posterior (`no-after`) | `c-change`: el cambio quedó en firme, y el tráfico no volvió; `c-detection` |
| Un indicador: la latencia del dinero, medida como siempre cumplida (`always-true`) | `b-change`: los dos análisis aprobaron la versión lenta; `b-entrance`: le respondió a la entrada; `b-worker`: su worker sirve |
| La regla de las migraciones: una migración que renombra una columna que escribe la versión anterior (`migration`) | `a-schema`: la versión anterior le respondió a la entrada con errores del servidor sobre el esquema nuevo; y cada comprobación del caso (a) que necesita que el cambio quede en firme |

## Los contratos

`make test-contracts` (ADR 142) compara lo que publica la rama con lo que publica main: el documento OpenAPI con
oasdiff, que falla ante un cambio incompatible que [api/declared-changes.md](api/declared-changes.md) no declara, y
cada versión de los esquemas de los eventos, que solo puede ganar campos opcionales salvo que
[events/declared-changes.txt](../events/declared-changes.txt) declare el cambio con su motivo. `CONTRACTS_BASE=<commit>`
compara con otra base. Solo una prueba fallida de los esquemas es un cambio incompatible: una corrida que se detiene
antes de sus pruebas (Maven sin descargar, el código sin compilar), o que termina sin correr ninguna, falla y dice que
no comparó nada. El comando comprueba primero esos veredictos, contra un sustituto de Docker. Junto a él:

- `make openapi` escribe `docs/api/openapi.json` a partir de una API y una base de datos propias; las pruebas
  de la pila comprueban que la API sirve exactamente ese archivo.
- Cada evento que el emisor de las pruebas (`TestEvents`) toma de la bandeja de salida se valida contra su esquema, y
  lo mismo cada mensaje de los seis tópicos de hechos de la pila completa al final de su caos (`ChaosTest`).
- Una corrida de todos los conjuntos falla cuando un tipo de problema de [api/problems.md](api/problems.md) nunca se
  provocó (salvo los que solo provoca la pila completa, y `access-denied`, al que hoy no llega ninguna solicitud,
  ADR 142) o cuando la API respondió uno que el catálogo no tiene; y el catálogo y el código deben nombrar los mismos
  tipos.
- Los dos ejemplos de verificación de [events/webhooks.md](events/webhooks.md) se corren contra una entrega real.
- Una prueba de arquitectura mantiene cada módulo dentro de sus límites y el SQL de cada módulo dentro de su propio
  esquema.

`make test-previous` (ADR 227) vigila la regla de las migraciones: cada una deja funcionando la versión anterior, ya
que un cambio de versión la corre mientras esa versión sirve. Cuando un archivo de las migraciones cambió desde la
versión anterior, crea una base de datos de pruebas, la lleva al esquema de esta versión con los trabajos de migración de
esta versión (`ThisVersionSchemaTest`), y corre sobre ella las propias pruebas de humo de la versión anterior, desde
su propio commit: cada operación que mueve dinero, el plan de cuentas, las reservas, las tarifas, los pagos, las
dispersiones, los webhooks, la conciliación, los tokens y los reportes. La versión anterior es `PREVIOUS`:
`origin/main` en una rama, y en main el commit en el que estaba main antes de subir. Cuando ninguna migración cambió
entre ellas, no corre nada. Su resumen es `target/previous/backend/tests/target/previous-summary.txt`.

## Los esquemas oficiales de ISO 20022

Los mensajes del riel, del banco y de la liquidación siguen la estructura de ISO 20022. Se validan contra los
esquemas oficiales solo cuando una persona descarga esos esquemas (ADR 145, ADR 153): `make test-iso20022
ISO20022_SCHEMAS=<folder>` escribe un ejemplo de cada mensaje con los escritores propios de los servicios y lo valida
contra el esquema oficial de su versión exacta, tomado de esa carpeta, que queda fuera del repositorio. Sin la
carpeta, la comprobación intenta con el archivo oficial, que hoy rechaza las descargas automáticas: entonces la
comprobación falla y lo dice; nunca pasa sin validar. Ni el CI ni ninguna otra comprobación del repositorio valida
contra ellos.

## El panel

`make test-web` (ADR 146, 147) corre las pruebas unitarias del panel en el contenedor de sus herramientas, con su
cobertura, y luego el panel en un navegador real: Chromium de la imagen de Playwright de la versión que fija
`web/package.json`, contra la pila de pruebas con sus datos de demostración, creada para la corrida y eliminada al
final. `make test-web-unit` corre solo las pruebas unitarias, sin pila. `PLAYWRIGHT_ARGS` le pasa argumentos a
Playwright, como un archivo o `--grep`.

- **Pruebas unitarias** (Vitest, `web/src/**/*.test.ts`): el dinero y su lectura, los porcentajes y los plazos, los
  formatos, el nombre con el que se guarda una descarga, las decisiones que una pantalla toma a partir de una
  respuesta, una escritura pedida dos veces mientras va en camino, lo que los textos del panel dicen del producto
  y que lo que cuentan concuerde con su número, y que las listas de rutas y diálogos que recorre el navegador sean las
  del router y las del código.
- **Los caminos** (`web/e2e/flows.spec.ts`): iniciar sesión; una billetera que recibe un pago por el simulador,
  visto en el tablero y en su recorrido, reembolsado, y una dispersión solicitada con su lote cerrado; un ajuste que
  propone una persona y aprueba otra; un token cuyo secreto se muestra una vez; el libro mayor sellado y verificado;
  un observador que no ve ninguna acción que no pueda hacer; una persona que cambia su propia contraseña e inicia
  sesión con la nueva.
- **Los casos límite** (`web/e2e/edge-cases.spec.ts`), una prueba cada uno: un doble clic y un doble envío; una red
  lenta y una rápida; una respuesta perdida y el reintento del programa cliente con la misma clave; respuestas fuera
  de orden; dos pestañas a la vez, también con la sesión cambiada en una de ellas; una sesión que termina, distinguida
  de un permiso que le falta al rol; una pantalla abierta desde el menú, que empieza arriba, mientras que volver atrás
  regresa adonde estaba la persona; y un filtro cambiado más abajo en una pantalla, que la deja donde estaba.
- **La comprobación mecánica** (`web/e2e/layout.spec.ts`): cada ruta, cada diálogo y los estados de cada pantalla que
  lee (cargando, error y sin permiso, y vacía para una lista), a 1.280, 1.440, 1.920 y 390 píxeles de ancho y en cada
  idioma del panel, medidos en el DOM: nada se sale de su caja ni de la ventana, salvo lo que se desplaza, lo que se
  corta con puntos suspensivos o lo que a propósito solo leen los lectores de pantalla, listado en la comprobación con
  su motivo. Cada ruta, cada diálogo y cada estado se abren una vez y se miden a cada ancho cambiando el tamaño de la
  ventana: el código del panel no lee ningún ancho de la ventana, solo su estilo lo hace, y una prueba unitaria lo exige
  (`web/src/surfaces.test.ts`), así que una pantalla a la que se le cambia el tamaño se acomoda como una abierta a ese
  ancho ([ADR 299](adr/0299-the-mechanical-check-resizes-the-window-for-every-width.md)). Cada ruta y cada diálogo
  también pasan la comprobación automática de accesibilidad (axe) sin ningún hallazgo de impacto serio o crítico,
  ningún código de la API se muestra tal como llegó, y el navegador no rechaza nada bajo la política de seguridad de
  contenido del panel. La comprobación de cada idioma corre en un navegador propio, todas a la vez, después de los
  archivos de pruebas que la preceden y antes de los que la siguen; el resumen de la corrida dice la memoria máxima que
  usó el contenedor de cada navegador (ADR 285).
- **La seguridad del panel** (`web/e2e/security.spec.ts`): los encabezados de las páginas del panel y de las
  respuestas de la API a través de él, transporte estricto solo por HTTPS, la cuenta de usuario de ejemplo nombrada
  como sintética en una pila local y que conserva la contraseña de la demostración, los datos nombrados como
  sintéticos a la vista en cada pantalla, también en una ventana baja y con el menú cerrado en una pantalla angosta, y
  un nombre escrito en HTML, mostrado como texto.
- **El escaneo pasivo** (`deploy/test/scan.yaml`, ADR 183), después del navegador: ZAP rastrea el servidor web del
  panel, envía las solicitudes del plan (las páginas del panel, las respuestas públicas de la API y sus rechazos, la
  consola del simulador), comprueba el estado de cada respuesta, y lee cada respuesta solo con sus reglas pasivas, sin
  enviar ningún ataque. Cualquier alerta que quede, incluidas las informativas, hace fallar la corrida; una aceptada
  se filtra en el plan con su porqué y su fecha de revisión (ADR 182). ZAP corre en una red propia que solo llega al
  servidor web, a nada fuera de la máquina. `make test-scan` corre solo el escaneo.
- **Una carga pequeña** (ADR 268), después del escaneo: el propio comando de [la carga](performance/README.md)
  por unos segundos, para ver que corre, con las comprobaciones del dinero después. Nada juzga cuánto tardó algo.
- **Los registros** (ADR 179), al final: en los registros de cada servicio de la pila se busca cada secreto, cookie,
  documento y cuenta que usó la corrida, como al final de `make test-stack`.
- **Los documentos** (`web/e2e/documents.spec.ts`, ADR 274), que no necesitan pila (`make test-documents` corre solo
  esas pruebas): cada diagrama de los documentos se dibuja, en los dos temas, y cabe en una columna de texto; y en
  cada dibujo y cada gráfica, en los dos temas, se mide la caja de cada texto: ninguna se sale de su lienzo, de la
  caja en la que se puso, ni queda encima de otra.

Ninguna prueba se reintenta; una falla guarda su traza y su reporte en `web/test-results`. La comprobación mecánica
mide, no juzga: una pantalla puede pasarla y aun así leerse mal, y una comprobación automática de accesibilidad
encuentra solo una parte de lo que hace accesible una interfaz.

## Las imágenes del panel

`make captures` (ADR 276) hace las imágenes del panel, el GIF de la portada y un video, en cada idioma. Un script,
`web/captures`, maneja el panel en el navegador de sus pruebas, contra la pila de pruebas con sus datos de
demostración, creada para cada idioma y eliminada al final, con las palabras de la demostración escritas en ese idioma
([ADR 284](adr/0284-the-demo-data-and-the-captures-in-each-language.md)); y FFmpeg convierte en archivos lo que vio el
navegador, en `target/captures/<language>`. Dos corridas hacen los mismos archivos.

- Las escenas y los parámetros están en [Comandos](commands.md#escribe-lo-que-muestran-los-documentos). `CAPTURE_LANGUAGE`
  nombra los idiomas, inglés y español si no se dice: cada uno es el del panel, y el del archivo de
  `web/captures/texts` con las palabras de las películas, de los documentos que muestran las imágenes del panel y de
  los nombres de la demostración que busca el script. `CAPTURE_THEMES` nombra los temas; el panel solo tiene el claro,
  así que el claro y el oscuro dan el mismo archivo, y hay uno de cada uno.
- Las imágenes y el GIF que salieron distintos de los de `docs/captures` toman su lugar, y el manifiesto que está ahí
  dice el commit del que vienen: por eso, solo cuando no hay nada más pendiente de commit. El video nunca se guarda.
- El video se mide mientras se hace: su tamaño y cuánto dura, que nunca está en negro, y que en la mitad de cada
  una de sus partes muestra la imagen que el script tomó para ella.

`make test-web`, y con él el CI, corre una escena antes de sus pruebas, para ver que el script corre. No guarda
ninguna imagen, ni compara ninguna.

## Análisis estático

`make lint` (ADR 148) corre cada comprobación, cada una con una herramienta fijada en un contenedor o con unas pocas
líneas del script, salvo `docker compose config` y Terraform, que corren en el host (Terraform desde `bin/`);
cualquier advertencia lo hace fallar, salvo una: los precios de la nube con más de 180 días. Cada comprobación corre
aunque haya fallado una anterior, y al final se nombran las que fallaron; `LINT_ONLY=<check>,...` corre algunas de
ellas.

- `java`: el backend, sus pruebas y sus benchmarks compilados con cada advertencia del compilador (`-Xlint:all`) y con
  Error Prone, con las advertencias como errores. Cualquier otra compilación del backend también falla ante una
  advertencia del compilador.
- `format`: las fuentes de Java contra palantir-java-format, a través de Spotless. `make format` lo escribe, y también
  el formato del panel.
- `panel`: TypeScript en modo estricto sobre el panel, su configuración y sus pruebas; ESLint, sin ninguna advertencia
  permitida; y el formato de Prettier.
- `dockerfiles` (hadolint, y las bases de las imágenes que construye este proyecto: cada `FROM` de una imagen de un
  registry, fijado por su digest y nombrado como lo nombra `x-base-images` de `compose.yaml`, ADR 187), `compose`
  (`docker compose config` sobre cada perfil), `workflows` (actionlint), `suppressions` (cada directiva que silencia a
  ShellCheck dice por qué, en su misma línea), `links` (lychee: los enlaces propios del repositorio y sus anclas, sin
  red) y `openapi` (las reglas de Spectral para OpenAPI, sobre
  `docs/api/openapi.json` y su español, `docs/es/api/openapi.json`).
- `chart` (`make chart` la corre sola, ADR 193): el chart de `deploy/chart`, sin un clúster, generado con cuatro
  conjuntos de valores (lo mínimo que debe dar un despliegue, todas las funciones encendidas, el ejemplo del clúster
  local, y todas las funciones encendidas en la forma azul-verde). `lint`: `helm lint --strict`; `schema`: cada
  conjunto generado, lo que lo comprueba contra `values.schema.json`; `kubernetes`: cada manifiesto generado, salvo
  los de Argo Rollouts (Rollout y AnalysisTemplate), que no tienen esquema entre los de Kubernetes, contra los
  esquemas de Kubernetes 1.37.0, la versión que corre el clúster local (kubeconform, estricto); `templates`: las
  pruebas propias del chart sobre sus plantillas (helm-unittest, `deploy/chart/tests`), con sus valores
  predeterminados, con todo encendido y con valores inválidos, cada uno rechazado con el mensaje que lo nombra;
  `security`: la revisión de buenas prácticas de Trivy sobre cada manifiesto generado. Helm y helm-unittest corren
  desde una imagen del proyecto construida a partir de los archivos que publican sus proyectos, cada uno cotejado con
  su suma de comprobación (`deploy/chart-tools`); los esquemas se leen de un commit de su repositorio público y se
  guardan en `target/chart`. `sh deploy/test/chart.sh <folder>` comprueba, en cambio, una copia del chart.
- `terraform` (ADR 197, 253): el Terraform de los dos entornos, el del clúster local y el de la nube, en
  `deploy/terraform`, sin un clúster y sin una cuenta de AWS. `format`: `terraform fmt -check`; `validate`: cada
  entorno y sus módulos con los proveedores que fija su lock file; `security`: la revisión de configuraciones erróneas
  de Trivy, la de la nube con los valores de cada tamaño; `opentofu`: la validación propia de OpenTofu sobre una
  copia, sin los lock files, desde una imagen del proyecto construida a partir de la que publica OpenTofu
  (`deploy/opentofu`).
- `cloud` (ADR 253, 254): lo que comprueba `make cloud-test`, en un contenedor sin red, y que el documento de
  [Lo que costaría la nube](operations/cloud-cost.md) dice lo que suman el código y los precios guardados.
  Advierte, sin fallar, cuando los precios tienen más de 180 días.
- `figures` (ADR 258): cada cifra y cada gráfica de los documentos de [las mediciones](performance/README.md) es la que
  dan los datos guardados de las corridas, y su prosa no tiene ningún otro número, salvo los que dicen que son dados;
  también las de la portada.
- `diagrams` (ADR 273): los diagramas de los documentos que salen del código son lo que el código da hoy
  (`make diagrams` los escribe), y cada nombre que usan los demás está en el lugar de donde dicen que viene.
- `social-preview` (ADR 304): `docs/social-preview.png` es un PNG de 1.280 × 640, de menos de 1 MB, con los píxeles que
  `make social-preview` dibuja hoy; sus textos se quedan en su lugar y se leen en la tarjeta de un enlace de 400 píxeles
  de ancho; y no dice más que la portada: su nombre, su primera frase y cuatro de sus palabras.
- `front-page` (ADR 272): los targets de make que nombran los documentos, salvo las actas de decisión, existen, y
  también las direcciones y los puertos que nombra la portada; cada número de la portada está en un párrafo, un ítem o
  una fila que enlaza de dónde viene; cada imagen de los documentos tiene su texto; la portada se lee en cinco
  minutos; y los dibujos son livianos, no corren nada y tienen su tema oscuro.
- `captures` (ADR 277): los archivos de `docs/captures` son los de su manifiesto y los que muestran los documentos,
  con las palabras que tiene `web/captures/texts` para cada uno; ninguno pesa más de 200 kB, o 1 MB un GIF, ni todos
  juntos más de 4 MB; ninguno tiene adentro nada más que su imagen; y un GIF dura quince segundos como mucho, y se
  queda tres en su última imagen.
- `reference` (ADR 278, 290): las listas de los documentos que salen del código son lo que el código da hoy
  (`make reference` las escribe): la configuración, los trabajos de fondo, los permisos, los tipos de problema, las
  rutas de los simuladores y las palabras de los comandos de `make help`; cada tipo de problema que responde el código
  tiene su sección en el catálogo de errores, en los dos idiomas, y cada sección es un tipo que responde; y a cada
  documento se puede llegar.
- `api-reference` (ADR 287, 288, 289): las páginas de [la referencia de la API](api/reference/README.md) y el
  documento OpenAPI en español son lo que `make api-reference` escribe hoy a partir del documento OpenAPI y de sus
  ejemplos grabados; cada operación tiene su resumen, su descripción y su lista de tipos de problema, y cada parámetro y
  cada campo, su descripción; cada ejemplo cumple su esquema, y una operación sin ejemplo tiene su razón; y cada texto
  en inglés tiene su español, con los mismos números, el mismo código y los mismos enlaces.
- `decisions` (ADR 279): las actas de decisión están numeradas, cada una con su estado en una sola forma y el mismo en
  los dos idiomas, enlazadas en los dos sentidos y en sus índices, cuyas tablas escribe `make reference`.
- `parity` (ADR 282): cada documento en inglés tiene su par en español, que lleva bajo su título el enlace a su inglés y
  la huella del inglés que traduce, y dice lo mismo: sus títulos, su código, sus números, sus enlaces, sus imágenes y sus
  diagramas; un documento en inglés que espera su español está en la lista de `deploy/docs/untranslated.txt`, con su
  razón; y los textos del panel y de las capturas tienen las mismas claves y los mismos huecos para los valores en cada
  idioma, con las formas de plural que necesita cada uno.
- `spelling` (ADR 300): el inglés de cada archivo que sigue el repositorio está escrito con la ortografía de Estados
  Unidos, y con un solo nombre para cada cosa: no queda, donde es prosa, ninguna palabra ni frase que
  [su lista](../../deploy/docs/spelling.txt) escriba de otra forma (`make spelling` las escribe). Una palabra dentro de
  un nombre de código, el código de Markdown, una dirección, y los archivos y textos que la lista guarda con sus razones
  se quedan como están, como el trabajo del CI que las reglas de main exigen por su nombre y los textos que responde la
  API.
- `version` (ADR 301): cada sitio que lleva la versión del producto lleva la del backend: el padre de cada módulo, el
  `package.json` del panel, el `version` y el `appVersion` del chart, `CITATION.cff`, y el documento de la API en cada
  idioma (`make version VERSION=<major.minor.patch>` los escribe todos).

Una advertencia se corrige en el código. El ADR 148 lista las supresiones que permite, cada una con su motivo.

## Cobertura

`make coverage` (ADR 149) corre cada conjunto de `make test` con el agente de JaCoCo en la única JVM de las pruebas,
luego las pruebas unitarias del panel con la cobertura de Vitest, y con ambas escribe la tabla de abajo: las líneas y
las ramas de cada módulo del backend, del backend entero y de las pruebas unitarias del panel. En la portada escribe
el total del núcleo del dinero. Solo el núcleo del dinero (ledger, payments, payouts, pricing y reconciliation) tiene
umbrales, de líneas y de ramas, en [coverage-thresholds.txt](../../deploy/test/coverage-thresholds.txt), y
`make coverage` falla cuando uno de sus módulos mide por debajo del suyo. Después de una corrida, el reporte de
JaCoCo, módulo por módulo y línea por línea, está en `backend/tests/target/site/jacoco-aggregate/index.html`.

La cobertura dice qué líneas y ramas corrieron las pruebas, no que las pruebas comprobaran lo que hacen. Las pruebas
de la pila completa y las pruebas del panel en un navegador corren los servicios en contenedores propios y no se
miden; la fila del panel cuenta solo sus pruebas unitarias. La fila de ledger-api cuenta como no recorrido lo que solo
corren los personalizadores del documento OpenAPI (`OpenApiConfiguration`: los códigos y los tipos de cada respuesta,
los errores, los límites, los párrafos con los que cierra cada operación), porque la aplicación de las pruebas no sirve
el documento (`ledger-tests.yaml` lo apaga). Lo que escriben se comprueba entero en su lugar: la prueba de los
contratos de la pila compara el documento servido con [openapi.json](api/openapi.json), y la comprobación
`api-reference` de `make lint` compara los párrafos de cada operación con sus extensiones, y cada ejemplo grabado con
la respuesta que declara su operación (ADR 297). Del resto de ledger-api, ninguna rama que las pruebas dejan sin
recorrer decide sobre dinero ni sobre un permiso. Lo que queda son las respuestas del publicador a los fallos más raros
de Kafka y a un cierre que se retrasa, y una traza que falta. También los valores por defecto de los ajustes del
publicador (las pruebas fijan cada uno) y su rechazo de un límite fuera de rango. Luego, los estados de la salud de un consumidor
que falla o cuya medida es vieja, y los medidores de la salud (las pruebas no exportan telemetría). Y por último, una
evaluación de las invariantes que otra mantiene ocupada, un tópico cuya declaración falla, el arranque del trabajo de
migración, que corre en un contenedor propio, y un secreto ya sellado cuando corre la migración de los secretos.

<!-- coverage:start -->
| Parte | Líneas | Ramas | Umbral (líneas / ramas) |
| --- | ---: | ---: | --- |
| ledger (núcleo del dinero) | 93,6 % | 76,5 % | 90 % / 75 % |
| payments (núcleo del dinero) | 91,3 % | 74,2 % | 90 % / 70 % |
| payouts (núcleo del dinero) | 91,5 % | 71,8 % | 90 % / 70 % |
| pricing (núcleo del dinero) | 99,3 % | 92,1 % | 95 % / 90 % |
| reconciliation (núcleo del dinero) | 92,8 % | 73,3 % | 90 % / 70 % |
| accounts | 97,8 % | 89,9 % | ninguno |
| common | 86,7 % | 70,4 % | ninguno |
| identity | 96,1 % | 80,2 % | ninguno |
| ledger-api | 73,6 % | 58,7 % | ninguno |
| ledger-worker | 25,4 % | 22,9 % | ninguno |
| rail-simulator | 20,4 % | 15,2 % | ninguno |
| webhooks | 93,1 % | 74,4 % | ninguno |
| backend, todos los módulos | 77,8 % | 62,4 % | ninguno |
| panel, sus pruebas unitarias | 5,7 % | 3,4 % | ninguno |
<!-- coverage:end -->

## Dependencias, licencias, secretos e imágenes

`make audit` (ADR 150) corre seis comprobaciones, cada una con una herramienta fijada en un contenedor o con unas
pocas líneas del script; `AUDIT_ONLY=<check>,...` corre algunas de ellas. Una vulnerabilidad conocida de gravedad
alta o crítica lo rompe, haya o no una versión corregida publicada; las de gravedad media y baja no, y GitHub las
lista como alertas de Dependabot. Un hallazgo se corrige actualizando lo que lo trae, o se exceptúa en
`.trivyignore.yaml` con su porqué y una fecha de revisión, como mucho tres meses adelante para una vulnerabilidad y un
año para una licencia (ADR 182).

- `exceptions`: cada excepción de `.trivyignore.yaml` tiene su declaración y su fecha de revisión (`expired_at`), cada
  alerta que acepta el escaneo pasivo (`deploy/test/scan.yaml`), su motivo y su fecha de revisión, y cada
  actualización que Dependabot deja en espera (`.github/dependabot.yml`), su motivo y la fecha en que se debe revisar;
  ninguna ha pasado su fecha. Ningún Dockerfile actualiza los paquetes de su base, y un paquete que alguno agrega
  queda justo debajo de su línea `# fix:` ([cómo llegan los parches](operations/images.md#cómo-llegan-los-parches),
  ADR 187).
- `dependencies`: Trivy sobre los poms y el lockfile del panel, en busca de vulnerabilidades conocidas de gravedad
  alta o crítica.
- `licences`: Trivy sobre las dependencias del backend y los paquetes instalados del panel, en busca de licencias
  de sus categorías prohibidas y restringidas. Las licencias aceptadas porque no obligan a la del propio proyecto
  están en `.trivyignore.yaml`, cada una con su motivo.
- `secrets`: gitleaks sobre toda la historia de cada rama, y sobre los cambios que aún no tienen commit. Lo que
  marca y no es un secreto se permite en `.gitleaks.toml`, cada cosa con su motivo.
- `images`: las cuatro imágenes del producto (API, worker, simulador y panel), escritas en archivos por
  `docker save` y leídas por Trivy (nunca a través del socket de Docker), en busca de vulnerabilidades conocidas de
  gravedad alta o crítica.
- `inventory`: los inventarios de componentes, que escribe otra vez como lo hace `make sbom` (ADR 189), contra NOTICE:
  cada paquete encontrado en una imagen, salvo los módulos propios del proyecto, tiene su línea en la lista de
  paquetes de las imágenes de NOTICE, cada línea de ahí nombra un paquete que lleva alguna imagen, y cada licencia de
  esa lista que pide más que conservar un aviso está aceptada en `.trivyignore.yaml`.

Trivy descarga su base de datos de vulnerabilidades cuando corre (pública, sin cuenta de usuario) y la guarda en un
volumen del proyecto; lee los poms de las dependencias del repositorio de Maven del proyecto, que antes llena la
compilación del backend, y nunca consulta los repositorios públicos de Maven. Un hallazgo es del día en que corrió la
comprobación: una dependencia puede volverse vulnerable sin ningún cambio aquí.

## El CI

`.github/workflows/ci.yml` (ADR 150) corre cada vez que se sube cualquier rama, en cada pull request y a mano, y sus trabajos
corren, cada uno después de `make ci-images-load` (más abajo), los targets de make de arriba, un trabajo para cada uno de
`make lint`, `make coverage`, `make test-stack`, `make test-contracts` (contra main) con `make test-previous`,
`make test-web`, `make audit`, `make test-cluster` y `make test-versions` (el caso de una versión rota de nacimiento,
ADR 235). Los trabajos corren lado a lado, cada uno dentro de su propio límite de tiempo, solo con acceso de lectura al
repositorio y sin ningún secreto. Entre ejecuciones, el CI guarda el repositorio de Maven y las imágenes que fija
`compose.yaml` (`make ci-images-save` las escribe en una carpeta, un archivo por imagen, y `make ci-images-load` las
vuelve a cargar), salvo la imagen de observabilidad en el trabajo de la pila completa, cuya ejecución la descarga mientras
construye las imágenes (ADR 222); solo las ejecuciones de main las escriben, y todas las ejecuciones las leen (ADR 224). La
imagen del nodo del clúster local no es una de ellas, y los dos ensayos la descargan en cada ejecución (ADR 195).

Cuando un trabajo falla, guarda sus reportes por cinco días como artefactos de la ejecución: los reportes de las pruebas,
los registros de la pila, los reportes de los contratos y las trazas del navegador. Los trabajos que corren una pila o un
clúster guardan su resumen, con el tiempo de cada paso, en cada ejecución que no se canceló, haya pasado o fallado: el
de la pila completa, el del panel y los de los dos ensayos, con sus reportes y los registros de las cargas de trabajo.
Cada uno de esos resúmenes anota la velocidad propia del runner, medida con lo que no depende del código del producto
(un conteo fijo en el shell, antes de que corra cualquier otra cosa, y el primer arranque de Kafka): dos ejecuciones se
comparan con ella antes de que una diferencia entre sus tiempos se lea como del código (ADR 237). El trabajo del núcleo
guarda de la misma forma el tiempo de cada clase de pruebas. El trabajo de la auditoría guarda por treinta días los
inventarios de componentes que escribió.

El análisis de código de GitHub sobre el Java, que lee mientras se compila (ADR 275), y sobre el TypeScript corre en
su propio flujo del CI (`codeql.yml`), cada vez que se sube cualquier rama salvo las de Dependabot, y sus alertas en una rama se
corrigen antes de que main avance hasta ella (ADR 271); la comprobación contra los esquemas oficiales de ISO 20022
corre en otro (`iso20022.yml`), solo a mano. Main no exige ninguno de los dos. La publicación de las imágenes de una
versión (`release.yml`, ADR 194) corre solo a mano, sobre el tag de una versión cuyo commit lleva esa versión
(ADR 301).

Un cambio llega a main solo después de que el CI pasa en su rama, y main avanza hasta él por fast-forward.

Lo que tarda mucho o juzga una máquina corre solo a mano: el ensayo de las alertas; las mordidas del entorno de la
nube; dos de los tres cambios de versión; y la carga, los benchmarks, el caos y la base de
datos que vuelve atrás, de los que el CI solo corre una carga pequeña y un experimento corto, para ver que los
comandos funcionan (ADR 268).

## Cómo se agrega una prueba

- Una garantía de la base de datos: agrega su caso a la clase del esquema en `tests/guarantees` (`IdentityCases`,
  `LedgerCases` y las demás); la prueba del inventario nombra cualquier garantía que no tenga ninguno.
- Una propiedad: un método con `Property.of(name, generator).cases(normal, soak).check(...)`, cuyo generador saca sus
  valores de la fuente aleatoria del caso.
- Un escenario de concurrencia: `Concurrency.round(name, threads, operations, operation)` dentro de un ciclo de
  `Concurrency.rounds()`.
- Un caso límite: un método de prueba en `tests/edgecases`, con el tag `edge-cases`.
- Un control de seguridad: una prueba en `tests/security`, con el tag `security`, que falla si se quita el
  control, y su fila en [security/controls.md](security/controls.md).
- Un camino por los servicios reales: una prueba en `tests/stack`, con el tag `stack`, que crea su propia
  organización a través de la API (`TestOrg`) y espera condiciones, nunca un tiempo fijo.

## Dependencias de las pruebas

JUnit y AssertJ, en las versiones que maneja el parent de Spring Boot; json-schema-validator, para los esquemas de los
eventos; ArchUnit, para los límites de los módulos; y el soporte de pruebas de Spring, cuyos sustitutos de una
solicitud prueban un filtro de seguridad aislado. Las del panel: Vitest, Playwright y axe-core, y la edición pequeña
de Mermaid, que dibuja los diagramas de los documentos en el navegador de las pruebas. Las de las comprobaciones
estáticas y la cobertura: Error Prone, Spotless con palantir-java-format y JaCoCo, descargadas por Maven; ESLint,
typescript-eslint y Prettier, con las herramientas del panel; y hadolint, actionlint, lychee y Spectral, como
imágenes. Las del chart: Helm 4.3.2 y helm-unittest 1.3.0, en la imagen propia del proyecto que las contiene
(`deploy/chart-tools`, donde una versión nueva cambia su URL y su suma de comprobación), kubeconform 0.8.0, como
imagen, y los esquemas JSON de los objetos de Kubernetes que descarga, de un commit fijado en `deploy/test/chart.sh`,
con la revisión de Trivy. `make audit` y `make sbom`: Trivy y gitleaks, como imágenes. El escaneo pasivo: ZAP, como
imagen. Las imágenes del panel: FFmpeg, como imagen, fijada en `deploy/captures/ffmpeg.Dockerfile`, que Dependabot
vigila ([ADR 298](adr/0298-ffmpegs-image-is-watched-and-hardened-as-the-others.md)). Solo las usan las
pruebas, las comprobaciones, los inventarios de componentes (`make sbom`) y las imágenes del panel, y están listadas
con sus licencias en [NOTICE](../../NOTICE), con las imágenes de las herramientas de las comprobaciones (oasdiff, curl y
la del navegador).
