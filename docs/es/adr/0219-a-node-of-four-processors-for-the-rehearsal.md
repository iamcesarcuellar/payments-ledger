# 219. Un nodo de cuatro procesadores para el ensayo

[English](../../adr/0219-a-node-of-four-processors-for-the-rehearsal.md) <!-- source: sha256 6c2bea90982a2316 -->

- Estado: aceptada; modifica [ADR 195](0195-a-local-cluster-on-kind-with-one-node.md) y
  [ADR 203](0203-the-clusters-commands-and-the-deployment-rehearsal.md)
- Fecha: 4 de diciembre de 2026

## Contexto

El runner del CI tiene cuatro procesadores, y la máquina de un desarrollador, muchos más. El kubelet del nodo de kind
les ofrece a los pods todos los procesadores de la máquina, y el planificador pone un pod solo donde lo que pide cabe en
lo que ofrece el nodo: un conjunto de solicitudes que cabe en una máquina grande falla en el runner. Pasó una vez,
cuando los pods de la protección y los trabajos de migración pidieron más de cuatro procesadores a la vez, y solo se
descubrió en el CI. La observabilidad dentro del clúster (ADR 217) pide más.

## Opciones consideradas

1. Confiar en que el CI lo encuentre.
2. Limitar el contenedor del nodo a cuatro procesadores del tiempo de la máquina (`docker update --cpus`), y nada más.
3. Hacer además que el kubelet les ofrezca a los pods solo esos, dejándole el resto al sistema (`systemReserved.cpu` en
   su configuración).

## Decisión

La opción 3, si se pide: `CLUSTER_CPUS=<n>` (`make cluster-up` y `make test-cluster`; el CI fija 4). Entonces
`cluster.sh create` escribe en la carpeta del clúster una copia de `deploy/cluster/kind.yaml` con una línea más, el
`systemReserved.cpu` del kubelet, igual a los procesadores de la máquina menos n; crea el clúster a partir de esa copia
y limita el contenedor del nodo a n procesadores del tiempo de la máquina. El planificador ve lo que ofrece el nodo del
runner, y las cargas de trabajo no reciben más tiempo que allí. Sin `CLUSTER_CPUS`, el clúster lo describe solo
`kind.yaml`, como antes.

La opción 2 hace más lento el nodo, pero planifica como en la máquina grande, que es lo que falló. La opción 1 gasta
una ejecución del CI en lo que una corrida aquí puede encontrar.

## Consecuencias

- El ensayo del despliegue con la observabilidad encendida pasa aquí con el nodo en cuatro procesadores antes de que se
  suba.
- El parámetro se aplica cuando se crea el clúster; en un clúster que ya está arriba no cambia nada.
- En el runner del CI, lo que se le deja al sistema es cero: su nodo ya ofrece cuatro.
