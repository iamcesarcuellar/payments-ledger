# 263. El operador de Strimzi maneja los tres brókeres

[English](../../adr/0263-strimzis-operator-runs-the-three-brokers.md) <!-- source: sha256 875c4fce373c826d -->

- Estado: aceptada; modifica [ADR 196](0196-the-clusters-tools-downloaded-pinned-and-checked.md) y
  [ADR 199](0199-one-postgresql-and-one-kafka-of-the-environments-own.md)
- Fecha: 7 de diciembre de 2026

## Contexto

Tres brókeres y tres controladores, con sus certificados, usuarios, reglas, volúmenes y reglas de red,
son más de lo que un módulo de Terraform debería detallar, y alguien tiene que cuidarlos mientras los experimentos
los quitan.

## Opciones consideradas

1. StatefulSets en un módulo propio, como el bróker único (ADR 199): los certificados, los usuarios y sus
   reglas tendríamos que hacerlos y rotarlos nosotros.
2. Strimzi, el operador de Kubernetes que la comunidad de Kafka mantiene dentro de
   la Cloud Native Computing Foundation.
3. Los charts de un fabricante, con imágenes que piden una suscripción.

## Decisión

La opción 2: Strimzi 1.3.1 (Apache License 2.0), desde el chart que publica su proyecto, cotejado con su
digest publicado cuando `make cluster-tools` lo descarga, y sus dos imágenes fijadas en `compose.yaml` y cargadas
en los nodos como cualquier otra (ADR 200). Corre en un namespace propio, `strimzi`, que solo admite pods
restringidos, y vigila solo el namespace del producto. Los brókeres los genera un chart pequeño en el módulo
`brokers`: dos node pools, un Kafka y tres usuarios.

## Consecuencias

- Nada de esto está en el chart del producto, que toma la dirección de Kafka como antes. El CI no lo corre: su `make
  cluster-tools` descarga el chart con los demás, 130 KB, y nada lo instala ahí.
- Strimzi 1.3.1 corre Kafka de la 4.2.0 a la 4.3.x: no la 4.4. El único bróker de la otra forma es 4.4,
  así que los tres son de una versión más antigua, la de la nube (ADR 244).
- Sus definiciones (Custom Resource Definitions) son del clúster: llegan con el chart y se van con el clúster.
- Una versión de Strimzi está atada a las versiones de Kafka y de Kubernetes para las que se hizo;
  moverla es un cambio del chart, de su imagen y de la imagen de Kafka, juntos.
