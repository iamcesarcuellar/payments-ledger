# 264. Tres nodos, si se piden

[English](../../adr/0264-three-nodes-on-request.md) <!-- source: sha256 8c36d75e1c49ea20 -->

- Estado: aceptada; modifica [ADR 195](0195-a-local-cluster-on-kind-with-one-node.md),
  [ADR 200](0200-the-clusters-images-are-loaded-never-pulled.md) y
  [ADR 225](0225-versions-change-blue-green-not-by-percentages.md)
- Fecha: 7 de diciembre de 2026

## Contexto

El clúster local tiene un nodo (ADR 195): muestra que el chart se instala y corre, y no puede mostrar
lo que un nodo perdido le hace al producto, ni un Kafka con un bróker en cada nodo (ADR 262). La máquina tiene
24 GB, y una parte de ellos es de otros proyectos.

## Opciones consideradas

1. Tres nodos siempre.
2. Tres nodos si se piden, uno por defecto: `CLUSTER_NODES=3` cuando se crea el clúster; si no, apagado.
3. Dos nodos.

## Decisión

La opción 2. Tres es el menor número con un bróker en cada uno; el clúster que está arriba conserva
los nodos que tiene.

- **El nodo del plano de control también recibe pods**, como lo hace cuando es el único.
- **Lo que es único se queda en ese nodo**: la base de datos, cuyo volumen no podría seguirla;
  la entrada, cuyo puerto es el de ese nodo; la observabilidad y los operadores de Kubernetes.
  Eso deja poco espacio ahí, así que los pods del producto se reparten entre los otros dos. Cada uno de los tres
  tiene un bróker y un controlador de Kafka. Vaciar uno de los otros dos se lleva un bróker, un controlador y pods
  del producto, y el operador de usuarios de Strimzi cuando está ahí, al que nada espera.
- **Límites.** El nodo del plano de control puede tomar 7.424 MiB y cada uno de los otros, 6.656: 20.736 MiB.
  A cada kubelet se le dice que aparte toda la memoria de la máquina salvo 6.144 MiB, que quedan para sus pods,
  ya que un kubelet dentro de un contenedor ve la memoria de toda la máquina y aceptaría más pods de los que caben
  en el límite de su nodo.
- **Lo que piden los pods del producto** es lo que se vio que tomaban, no los 768 MiB que cada uno puede
  tomar: 512 para la API y el worker, 384 para el simulador. Con un nodo vaciado en medio de un cambio de versión,
  los otros dos tienen las dos versiones; cuando pedían todo lo que pueden tomar, no cabían, y el nodo no se pudo
  vaciar.
- **Las imágenes** se cargan en cada nodo, o únicamente en el del plano de control cuando solo sus pods las usan.

## Consecuencias

- Los experimentos en tres nodos necesitan una máquina con unos 21 GB libres para Docker; el runner del CI
  tiene 16 GB, así que el CI sigue con un solo nodo (ADR 268).
- Crearlo tarda más: tres nodos que preparar, e imágenes que cargar en cada uno.
- El disco de cada nodo es el de la máquina: tres nodos tienen tres copias de lo que se carga en todos.
