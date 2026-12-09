# 116. La salud del sistema: conteos y edades de todo el sistema, medidos por el worker, con estados según umbrales

[English](../../adr/0116-the-health-of-the-system.md) <!-- source: sha256 067a3361ece28f1f -->

- Estado: aceptada; modifica [ADR 85](0085-consumer-lag-measured-by-the-worker.md) y [ADR 91](0091-the-ledger-side-as-a-third-consumer.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Lo que el sistema mide (la bandeja de salida, el atraso de los consumidores, la proyección, los trabajos de fondo) solo
salía de él como métricas, que el navegador no lee y que una pila local sin su contenedor de observabilidad no guarda.
Un operador de una organización necesita saber si las cifras en pantalla están actualizadas y si el trabajo de fondo
va al día.

## Opciones consideradas

1. Dejar que el panel lea el endpoint de métricas.
2. Dejar que la API lo calcule todo al leer, preguntándole al worker.
3. Seguir haciendo lo que el ADR 85 fijó para el atraso: el worker mide lo que lo necesita y lo guarda en la base de
   datos, la API lo lee, y cada medición lleva su instante.

## Decisión

La opción 3. `GET /api/v1/health` responde: la bandeja de salida (los eventos que esperan y la edad del más antiguo),
que la API lee en el momento; el atraso, los reintentos y los eventos fallidos de cada consumidor, tal como el worker
los midió por última vez (`common.consumer_lag`); el estado y la generación de cada proyección; y cada trabajo
de fondo tal como el worker lo midió por última vez en `common.job_status`: si está encendido, cuándo terminó bien por
última vez y cuándo falló por última vez (solo la clase de la falla), qué tiene pendiente y desde cuándo, y otros
conteos. Los trabajos son la incorporación de los deltas a los saldos, el vencimiento de las reservas, el sellado, la
liquidación de pagos, devoluciones y reembolsos con el riel, el envío de los lotes de dispersiones (pendiente: los
lotes sin enviar; al lado se dicen los lotes que el banco no ha respondido y las dispersiones que esperan el siguiente
corte, porque esperan por diseño), las entregas de webhooks (pendiente: las que ya deben enviarse; al lado, las que
esperan un reintento, las fallidas y los destinos desactivados), el buzón de la conciliación (los archivos guardados y
sin conciliar; al lado, los que esperan al anterior) y la evaluación de las invariantes. Cada módulo describe sus
trabajos (`MonitoredJob`) y lee de su propio esquema lo que tienen pendiente; la corrida de un trabajo se conoce por la
observación que ya hace, o el trabajo mismo la dice (`JobRuns`). El monitor del worker mide cada trabajo cada 5 s.

Cada cifra lleva el instante de su medición; una más vieja que `ledger.health.stale-after` (1 min) se marca como
vieja, y su parte queda en `bad`, en vez de pasar por una cifra de ahora (el worker se detuvo, por ejemplo).
Cada parte tiene un estado: `ok`; `attention` cuando algo espera más que el primer umbral, un consumidor llega
al primer umbral de atraso o reintenta, una proyección se reconstruye, o un trabajo está apagado o falló
la última vez; `bad` pasado el segundo umbral, con eventos fallidos de un consumidor, o con una medición vieja. Los
umbrales (`ledger.health.*`: la bandeja de salida, 30 s y 2 min; un consumidor, 100 y 1.000 eventos; un trabajo, 2 y
10 min) son límites de operación de esta pila local, no cifras de rendimiento. El estado general es el peor.

Estas cifras son del sistema: conteos y edades sobre todas las organizaciones, nunca datos de una organización, porque
la bandeja de salida, los offsets de Kafka y los trabajos no se guardan por organización (ADR 85). La respuesta también
lleva las invariantes de la organización activa (para quien pueda verlas), y la pantalla del panel dice cuál es cuál.
El permiso sigue siendo `events.view`, que tienen todos los roles y que puede ser el alcance de un token: las cifras no
llevan datos de ninguna organización, y son lo que le dice a un operador, o a un sistema de monitoreo de la
organización, si el tablero y los extractos están actualizados.

## Consecuencias

- Una pantalla y una lectura muestran si los eventos y los trabajos van al día, y si una cifra es vieja.
- Lo que cuesta: los conteos y las edades de todo el sistema le dicen a cada miembro, de cualquier organización,
  qué tan ocupada está la pila compartida (nunca de quién es la actividad); un despliegue compartido por
  organizaciones que no deben enterarse de eso restringiría `events.view` a quienes lo operan. El monitor lee lo que
  cada trabajo tiene pendiente cada pocos segundos, en todo el sistema.
