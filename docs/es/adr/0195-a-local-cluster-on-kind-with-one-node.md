# 195. Un clúster local sobre kind, con un nodo

[English](../../adr/0195-a-local-cluster-on-kind-with-one-node.md) <!-- source: sha256 825becb8fe6ed99a -->

- Estado: aceptada; modifica [ADR 193](0193-the-chart-is-checked-without-a-cluster.md); modificada por [ADR 217](0217-the-observability-inside-the-local-cluster.md), [ADR 219](0219-a-node-of-four-processors-for-the-rehearsal.md) y [ADR 264](0264-three-nodes-on-request.md)
- Fecha: 3 de diciembre de 2026

## Contexto

El chart (ADR 190) se generó y se validó, pero nunca se instaló (ADR 193). Para instalarlo hace falta un clúster de
Kubernetes que corra en un portátil y en el runner del CI, que no cueste nada, que no pida ninguna cuenta de usuario,
que se cree con un comando y se destruya con otro, que corra la versión contra la que se validan los manifiestos, que
haga cumplir las políticas de red del chart y Pod Security, y que no deje nada en una máquina que tiene contenedores,
redes y volúmenes de otros proyectos.

## Opciones consideradas

1. kind: los propios nodos de Kubernetes como contenedores del Docker de la máquina, hecho por el proyecto Kubernetes
   para probar el propio Kubernetes, con imágenes de nodo publicadas para cada versión y un plugin de red que hace
   cumplir NetworkPolicy.
2. k3d: k3s, una distribución más pequeña de Kubernetes, en contenedores de Docker.
3. minikube con su driver de Docker.
4. Un emulador de la API de Kubernetes, sin nodos.

## Decisión

La opción 1, kind v0.33.0, descrito en `deploy/cluster/kind.yaml` y creado por el Terraform del entorno local
(ADR 197).

- **Un nodo**, el plano de control, que corre todas las cargas de trabajo. Su imagen es la que publica kind v0.33.0
  para Kubernetes 1.37.0, fijada por su digest. No hay ninguna imagen de 1.37.3 publicada para kind, así que los
  esquemas del chart pasan a 1.37.0 (`deploy/test/chart.sh`), la versión que corre el clúster: los manifiestos se
  validan contra el clúster en el que se instalan. kubectl es de la misma versión (ADR 196).
- **Una red propia.** El nodo se une a una red de Docker propia del clúster, `payments-ledger-cluster`, y no a la red
  compartida de kind, `kind`, que pueden usar los clústeres de otros proyectos: la destrucción del clúster
  la elimina, y la comprobación de que no queda nada puede decirlo.
- **Atado a esta máquina.** La API de Kubernetes escucha en 127.0.0.1, en un puerto que elige Docker; la entrada, en
  127.0.0.1:8704 (ADR 201). Nada escucha en otra dirección.
- **Como los contenedores de compose.** El nodo no arranca ni se reinicia por sí solo (`restart: no`), y tiene
  un límite de memoria de 10 GB: lo más que suman los límites de sus cargas de trabajo, con el plano de control y un
  margen. compose limita cada contenedor a 512 procesos (ADR 177); un pod no tiene ese campo, así que el kubelet
  limita cada pod a 512 (`podPidsLimit`).
- **Pod Security.** El namespace del producto hace cumplir el nivel `restricted` de Pod Security Admission:
  ningún pod ahí corre como root, conserva una capacidad, escala sus privilegios ni se queda sin su perfil de
  seccomp. De los contenedores que crea el entorno, el nodo es el único privilegiado.
- **El propio plugin de red de kind**, kindnet, que hace cumplir NetworkPolicy (ADR 202).

## Consecuencias

- Un nodo muestra que el chart se instala y corre, no cómo se reparten sus cargas de trabajo entre nodos:
  el reparto, y los presupuestos de interrupciones durante el vaciado de un nodo, necesitan un clúster de varios
  nodos, y este no lo es.
- El clúster vive en la memoria y el disco de Docker en la máquina; lo que ocupa está en
  [El clúster local](../operations/cluster.md).
- Una versión más nueva de Kubernetes es una imagen de nodo que publica kind, un kubectl nuevo y los esquemas
  del chart de la misma versión, cambiados juntos.
- La imagen del nodo pesa cerca de un gigabyte, que la máquina descarga una vez (y el CI, una vez por ejecución).
