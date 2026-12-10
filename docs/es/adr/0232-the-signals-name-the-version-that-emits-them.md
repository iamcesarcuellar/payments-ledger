# 232. Las señales nombran la versión que las emite

[English](../../adr/0232-the-signals-name-the-version-that-emits-them.md) <!-- source: sha256 04f704d50ffa4f36 -->

- Estado: aceptada; modifica [ADR 207](0207-the-model-of-the-signals-names-units-labels-and-a-cap-on-series.md)
- Fecha: 5 de diciembre de 2026

## Contexto

El recurso de las señales nombraba el servicio, su namespace, su instancia y su entorno
([ADR 207](0207-the-model-of-the-signals-names-units-labels-and-a-cap-on-series.md)), no su versión. Durante un cambio
corren dos versiones a la vez, y los análisis, los tableros y quien lee un registro tienen que distinguirlas. Los pods
de cada versión llevan el hash de la plantilla en sus nombres, lo que distingue dos pods, no qué commit corren.

## Opciones consideradas

1. Solo el hash en el nombre del pod: los análisis lo pueden usar, una persona no lo puede asociar a un commit.
2. El tag de la imagen: en el clúster local, un tag hecho de los identificadores de las imágenes; en otras partes, el
   nombre de una versión publicada.
3. El commit a partir del cual se construyó la imagen, que cada imagen ya lleva en sus etiquetas
   ([ADR 188](0188-what-each-image-carries-and-what-it-leaves-out.md)).

## Decisión

La opción 3. La imagen asigna a `LEDGER_REVISION` el commit a partir del cual se construyó (`unknown` sin uno), y los
servicios ponen ese valor en el recurso como `service.version`: en cada métrica, span y registro que exportan, y en el
campo `service.version` de cada línea de su salida estándar. Prometheus lo guarda como la etiqueta `service_version`.

## Consecuencias

- Un valor por proceso, así que no agrega series propias; dos corren a la vez solo durante un cambio, y cada cambio
  agrega un valor que queda hasta que la conservación de los datos lo descarta. El catálogo lo limita a cuatro, lo que
  deja el ensayo de los cambios de versión en un Prometheus, y el tope de series lo cuenta como a cualquier etiqueta.
- Los análisis eligen los pods de la versión nueva por sus nombres, que llevan el hash; la versión es para las
  personas, los tableros y los registros.
- Una imagen construida desde un árbol con cambios sin commit lo dice (`-dirty`); las versiones del ensayo agregan el
  nombre del caso.
