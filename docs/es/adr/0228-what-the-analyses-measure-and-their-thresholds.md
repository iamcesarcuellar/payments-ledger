# 228. Qué miden los análisis de un cambio, con qué tráfico y con qué umbrales

[English](../../adr/0228-what-the-analyses-measure-and-their-thresholds.md) <!-- source: sha256 b61cacfa88097347 -->

- Estado: aceptada; modifica [ADR 217](0217-the-observability-inside-the-local-cluster.md)
- Fecha: 5 de diciembre de 2026

## Contexto

En la forma azul-verde ([ADR 225](0225-versions-change-blue-green-not-by-percentages.md)), una versión nueva toma el
tráfico solo si cumple los objetivos, y lo devuelve si incumple uno después del paso a la versión nueva. Los objetivos
y sus indicadores son código (`deploy/observability/rules/objectives.yaml`,
[ADR 209](0209-objectives-their-targets-and-their-windows.md)), y se leen del Prometheus de la observabilidad del
clúster. Antes del paso a la versión nueva, la API nueva no tiene tráfico propio; después, el tráfico es el de todos.

## Opciones consideradas

- Umbrales: la meta misma de cada objetivo (una proporción de errores por encima de 0,1 % hace fallar la disponibilidad
  del dinero), o el ritmo de consumo rápido al que las alertas despiertan a quien está de guardia, 14,4 veces el
  presupuesto (por encima de 1,44 %).
- Antes del paso a la versión nueva: ningún tráfico, o tráfico de prueba propio del cambio a través de una dirección a
  la que la entrada no llega.
- Sin datos: pasar, o fallar.

## Decisión

**El tráfico de prueba.** El análisis previo arranca un Job (el proveedor de Job de Argo Rollouts) que envía asientos
pequeños en COP, dos por segundo, a la API nueva a través de su Service de vista previa, `payments-ledger-api-preview`,
al que no llega ninguna entrada. Escribe en una organización propia de las comprobaciones, creada una vez a través de
la entrada por `deploy/cluster/version-checks.mjs`, cuyo token solo puede registrar asientos; el token y las dos
cuentas son un Secret. Una política de red deja que el pod de las comprobaciones llegue a los pods de la API en el 8080
y a nada más, y que nada llegue a él. El Job falla solo cuando se rechazan su token o sus cuentas (los indicadores
juzgan las respuestas).

**Lo que se mide.** Los cinco indicadores de los objetivos:
- la disponibilidad y la latencia del dinero solo en los pods de la API nueva (el nombre de la instancia lleva el hash
  de la plantilla), sobre las once rutas que mueven dinero;
- la entrega y la acumulación de los eventos y el trabajo de fondo, para todo el sistema (el worker nuevo consume
  desde que nace, [ADR 230](0230-the-new-worker-consumes-from-birth.md)).

**Los umbrales.** Los ritmos de consumo rápido de las alertas, los mismos en operación y en el ensayo:

| Indicador | Falla por encima de |
|---|---|
| money-availability | 0,0144 |
| money-latency | 0,144 |
| event-delivery | 0,144 |
| event-backlog | 0,072 |
| background-work | 0,144 |

Se eligieron en vez de las metas porque los análisis miden minutos de unos pocos cientos de solicitudes: con la meta,
una respuesta lenta en cien asientos haría fallar una versión, y el ritmo al que una alerta despierta a alguien es el
que una versión no debe alcanzar.

**Las ventanas.**
- Operación: el análisis previo mide una vez, después de 300 s de tráfico de prueba y 30 s para que llegue su última
  serie; el análisis posterior mide cada 60 s sobre 300 s, diez veces, y una falla lo termina.
- Ensayo (`CLUSTER_ANALYSIS=rehearsal`, como el ensayo de las alertas acorta sus ventanas,
  [ADR 213](0213-a-rehearsal-of-the-alerts-against-the-real-stack.md)): 60 s antes; 15 s, 60 s y seis mediciones
  después. Los indicadores y los umbrales son los mismos.

**Sin datos.** Antes del paso a la versión nueva, un indicador del dinero sin datos falla: la versión nueva tiene que
mostrar que lo cumple. Después del paso, y en los indicadores de los eventos, la falta de datos pasa: sin tráfico no hay
nada que juzgar.

**Quién lee Prometheus.** La política de red de la observabilidad solo admite en el 9090 los pods del controlador, por
sus etiquetas y su namespace.

## Consecuencias

- Lo que dejan pasar los umbrales: una versión cuyos errores o respuestas lentas se quedan por debajo del ritmo de
  consumo rápido, por ejemplo con el 1 % de sus operaciones fallando, pasa los dos análisis y gasta su presupuesto
  despacio, como lo mostrarían en horas las alertas de consumo lento. Los análisis dejan por fuera una versión que
  incumple rápido un objetivo, no cualquier regresión.
- Una solicitud de las comprobaciones que no recibe ninguna respuesta la cuenta el Job, no un indicador; una versión que
  no responde ninguna no pasa el análisis previo por falta de datos, y el análisis previo no detecta una que deja
  algunas sin respuesta.
- La primera muestra de una serie se pierde en `rate()`, así que los primeros errores de una versión pueden contar
  menos dentro de una ventana corta.
- En operación, un cambio dura unos dieciséis minutos una vez que sus pods están arriba: cinco y medio antes del paso a
  la versión nueva y diez después; en el ensayo, un minuto y medio antes y un minuto y medio después.
