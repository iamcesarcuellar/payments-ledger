# 225. Las versiones cambian en la forma azul-verde, no por porcentajes

[English](../../adr/0225-versions-change-blue-green-not-by-percentages.md) <!-- source: sha256 23ca18ad116474f1 -->

- Estado: aceptada; modifica [ADR 190](0190-the-charts-shape-and-what-it-leaves-outside.md) y
  [ADR 193](0193-the-chart-is-checked-without-a-cluster.md); modificada por
  [ADR 264](0264-three-nodes-on-request.md)
- Fecha: 5 de diciembre de 2026

## Contexto

El chart reemplazaba los pods de un servicio uno a la vez
([ADR 190](0190-the-charts-shape-and-what-it-leaves-outside.md)): cada pod nuevo recibía tráfico en cuanto pasaba su
sonda de preparación, nada medía la versión nueva antes de que sirviera, y nada la retiraba. En una medición en el
clúster local, bajo una carga constante de operaciones que mueven dinero a través de la entrada, una actualización de
las imágenes reemplazó todos los servicios a la vez, rebalanceó cada grupo de consumidores de dos a cuatro veces, y
dejó el camino del simulador sin un pod durante unos segundos (8 solicitudes de 6.978 sin respuesta, todas a través de
él). Una versión que responde a su sonda pero incumple un objetivo les habría servido a todos hasta que alguien lo
notara.

## Opciones consideradas

1. Actualizaciones graduales, como antes, con una comprobación después de ellas: para entonces, la versión rota ya ha
   servido.
2. Un despliegue canario: una parte del tráfico real va a la versión nueva, y crece mientras la versión siga en firme.
   Una parte de quienes usan el producto se encuentra con la versión sin medir, y en un nodo con una réplica por
   servicio las partes son gruesas.
3. Azul-verde: la versión nueva sube completa al lado de la que sirve y recibe solo tráfico de prueba, a través de una
   dirección propia, hasta que se miden sus indicadores; luego todo el tráfico pasa de una vez, y la versión anterior se
   queda lista un tiempo para recibirlo de vuelta.

## Decisión

La opción 3, como una forma del chart que se elige con un valor: `versionChange.strategy` es `rolling` por defecto, la
forma de antes, y `blueGreen` convierte la API, el worker, el panel y el simulador en Rollouts de Argo Rollouts
([ADR 226](0226-argo-rollouts-as-the-controller-of-the-changes.md)), con los mismos pods, sondas, límites, contextos de
seguridad y políticas de red. El entorno local la levanta con `make cluster-up CLUSTER_BLUE_GREEN=on`.

En la forma azul-verde del entorno local, cada servicio corre una réplica, y el worker, un pod con todos sus
consumidores: dos versiones completas deben caber en el nodo durante un cambio. Medido en el pico de un cambio, el nodo
usó como mucho 5,3 GiB de sus 12 en las corridas del ensayo en el portátil de desarrollo, y 5,7 GiB en la primera
ejecución del CI.

## Consecuencias

- Ninguna solicitud de la entrada llega a una API nueva antes de que su análisis haya pasado
  ([ADR 228](0228-what-the-analyses-measure-and-their-thresholds.md)). El worker es otro asunto: consume desde que nace
  ([ADR 230](0230-the-new-worker-consumes-from-birth.md)).
- El ensayo de los cambios de versión corre una réplica por servicio: varias réplicas de una versión, sus presupuestos
  de interrupciones y su reparto entre nodos son configuración que no ejercita.
- Quien instala el chart sin Argo Rollouts conserva la forma gradual, sin cambios.
- Durante un cambio, el clúster tiene dos versiones: cerca del doble de la memoria del producto.
