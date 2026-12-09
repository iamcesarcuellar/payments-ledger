# 200. Las imágenes del clúster se cargan, nunca se descargan

[English](../../adr/0200-the-clusters-images-are-loaded-never-pulled.md) <!-- source: sha256 622c0bd0a78629c4 -->

- Estado: aceptada; modificada por [ADR 234](0234-the-commands-of-the-changes-of-version.md) y
  [ADR 264](0264-three-nodes-on-request.md)
- Fecha: 3 de diciembre de 2026

## Contexto

El clúster local (ADR 195) corre las imágenes que construye esta máquina, las mismas que corren `make up` y
`make test-stack`, y las imágenes de sus dependencias que fija `compose.yaml`. Nada se publica en un registry antes de
la primera versión (ADR 194), y el entorno debe correr lo que se acaba de construir, no una imagen más vieja con el
mismo nombre; una imagen que le falta al nodo se debe nombrar de inmediato, en lugar de esperarla.

## Opciones consideradas

1. Un registry dentro del clúster o a su lado, con las imágenes subidas a él y descargadas por el nodo.
2. Las imágenes copiadas del Docker de esta máquina al nodo, y cada carga de trabajo con la política de descarga
   `Never`.

## Decisión

La opción 2, con el módulo `loaded-images`, que corre `deploy/cluster/cluster.sh load`.

- **Las cuatro imágenes del producto** (api, worker, simulator y web), como las construye compose, bajo un tag hecho
  de sus identificadores (`local-` y doce caracteres): una imagen reconstruida es un tag nuevo, así que sus pods se
  reemplazan, y una imagen nunca cambia bajo un tag que el clúster ya corrió.
- **Las imágenes de las dependencias** (PostgreSQL, Kafka y el servidor web de la entrada), bajo las referencias que
  fija `compose.yaml`. Una que le falta a esta máquina se descarga primero, como compose descarga lo que le falta; una
  fijada por su digest se nombra luego por su tag, que es como la conoce el nodo.
- **Cargadas con el propio comando de kind** (`kind load docker-image`), solo las que el nodo aún no tiene; luego se
  le pregunta al nodo por cada una, y debe tenerla con el identificador que tiene en esta máquina.
- **Nunca se descargan en el clúster.** Cada carga de trabajo pide su imagen con la política de descarga `Never`. La
  espera de `make cluster-up` (ADR 203) nombra en segundos, con su imagen, a un pod cuya imagen no está en el nodo, y
  detiene Terraform en lugar de esperar a que se le acabe el tiempo.

## Consecuencias

- Cada imagen está dos veces en el almacenamiento de Docker, en la máquina y en el nodo, hasta que se destruye el
  clúster.
- Un cambio en el código del producto llega al clúster una vez que sus imágenes se construyen otra vez (`make up` las
  construye, y también `make test-cluster`) y `make cluster-up` corre otra vez: se cargan con su tag nuevo, y el chart
  se actualiza.
- Un entorno real descarga imágenes firmadas de un registry (ADR 194); los valores del chart dicen de dónde (ADR 190).
