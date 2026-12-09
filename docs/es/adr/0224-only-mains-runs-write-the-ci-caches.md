# 224. Solo las ejecuciones de main escriben las cachés del CI

[English](../../adr/0224-only-mains-runs-write-the-ci-caches.md) <!-- source: sha256 15f33e59ebbfb7a2 -->

- Estado: aceptada; modifica [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)
- Fecha: 5 de diciembre de 2026

## Contexto

Cada trabajo del CI conserva dos cachés: su repositorio de Maven, bajo una clave que termina en el número de la
ejecución, y las imágenes que usa, bajo una clave hecha del hash de `compose.yaml`. Cada ejecución las escribía, en una
rama, en su pull request y en main. Las cachés de un repositorio comparten un almacén de 10 GB; pasado ese tamaño,
GitHub desaloja las cachés que llevan más tiempo sin usarse. El 5 de diciembre de 2026 el almacén tenía 29 cachés,
10,47 GiB: la rama de una actualización y su pull request habían escrito un conjunto cada uno (unos 3,8 GB por
conjunto, con las imágenes del ensayo, entre ellas la imagen de observabilidad de 2,8 GB), y ya no estaba ninguna caché
de main escrita antes que ellos. La ejecución de main después del último fast-forward no encontró ninguna caché en seis
de sus siete trabajos, ni por clave ni por prefijo, y corrió en frío: Full stack tardó 915 s, frente a 791 s en
caliente en la rama.

## Opciones consideradas

1. Seguir escribiendo en todas partes, con menos cachés o más pequeñas: sigue siendo una carrera contra el límite del
   almacén en cada rama.
2. Escribir solo en main; cada ejecución lee, por su clave exacta y luego por prefijo.
3. Borrar las cachés de las ramas después de cada fusión: un paso a mano, que las reglas de este proyecto no permiten.

## Decisión

La opción 2. Los pasos que guardan una caché corren solo cuando `github.ref` es `refs/heads/main`; una rama y su pull
request leen las cachés de main y no escriben ninguna. Un trabajo lee su caché de Maven por la clave exacta, luego por
el hash de los poms, luego por el nombre de su trabajo, luego por `maven-` a secas (la de otro trabajo, cuando la suya
se desalojó). Un trabajo lee sus imágenes por el hash de `compose.yaml`, luego por su prefijo `images-<job>-`: una rama
que cambia `compose.yaml` parte de las últimas imágenes de main de ese trabajo y descarga solo lo que cambió.

## Consecuencias

- El almacén guarda las cachés de main, un conjunto de unos 3,8 GB y el anterior hasta que se desaloja, dentro de su
  límite; la ejecución de main después de un fast-forward las encuentra.
- La ejecución de una rama que cambia un pom o `compose.yaml` descarga lo que le falta a la caché de main en cada una de
  sus ejecuciones, ya que nunca guarda; la primera ejecución en main después del fast-forward lo guarda.
- El trabajo de los cambios de versión ([ADR 235](0235-the-ci-rehearses-the-changes-of-version.md)) lee la caché de
  imágenes del ensayo del despliegue y nunca escribe una propia.
