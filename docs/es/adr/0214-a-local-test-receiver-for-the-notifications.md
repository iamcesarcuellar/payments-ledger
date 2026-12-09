# 214. Un receptor de prueba local para las notificaciones

[English](../../adr/0214-a-local-test-receiver-for-the-notifications.md) <!-- source: sha256 4471dfc4df58d0fc -->

- Estado: aceptada
- Fecha: 4 de diciembre de 2026

## Contexto

Las alertas necesitan un lugar adonde ir. Los lugares reales (un servicio que despierta a quien está de guardia, un
chat, el correo electrónico) piden una cuenta de usuario, una clave o un servidor, y le enviarían a un tercero lo que
hace la pila. Nada de este repositorio puede necesitar una cuenta de usuario, costar algo ni salir de la máquina. Aun
así, el camino de una regla a una notificación tiene que ser real y estar probado (ADR 213).

## Opciones consideradas

1. Sin Alertmanager: mirar la página de alertas de Prometheus.
2. Alertmanager con un receptor de un servicio de terceros.
3. Alertmanager con un receptor dentro de la máquina que guarda cada notificación donde Grafana la muestra.

## Decisión

La opción 3. Prometheus envía sus alertas a un Alertmanager propio de la pila (`prom/alertmanager`, fijado en
`compose.yaml`, sin privilegios y con la raíz de solo lectura), que las agrupa por alerta y envía cada notificación,
tanto de alertas disparadas como resueltas, como un webhook al colector del contenedor de observabilidad
(`deploy/observability/alertmanager.yaml`: `http://observability:8088/alerts`). El receptor de webhooks del colector
convierte cada una en un registro del servicio `alert-receiver`, que se guarda en Loki: la vista Explore de Grafana
los muestra, y el ensayo los lee para probar que cada notificación llegó. Nada sale de la máquina.

Lo que pondría en su lugar quien opere un despliegue real está escrito en `docs/operations/alerts.md`, no construido:
una ruta por gravedad, `critical` a un canal de guardia que despierta a una persona y `warning` a un canal que se lee
durante el día, cada uno con sus secretos leídos de archivos, y la misma agrupación.

La opción 1 no prueba nada más allá de Prometheus. La opción 2 necesita una cuenta de usuario y envía datos hacia
afuera.

## Consecuencias

- Cada notificación del ensayo se puede encontrar en Loki por el nombre de su alerta y por su estado.
- El receptor es un receptor de prueba: el repositorio nunca dice que una alerta le llegó a una persona.
- Alertmanager guarda sus silencios y su estado solo en memoria: se pierden con su contenedor, lo cual es una elección
  propia de una herramienta local.
