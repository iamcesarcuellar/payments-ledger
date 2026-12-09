# 10. Imágenes de contenedor: bases ligeras fijadas, construcciones por capas, sin funciones de BuildKit

[English](../../adr/0010-container-images.md) <!-- source: sha256 2d5bd296d34962bc -->

- Estado: aceptada; modificada por [ADR 187](0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md) y [ADR 188](0188-what-each-image-carries-and-what-it-leaves-out.md)
- Fecha: 26 de noviembre de 2026

## Contexto

La pila corre en un motor de Docker compartido que no tiene el plugin buildx, junto a otros proyectos. Las
imágenes deben construirse ahí sin cambios, reconstruirse rápido cuando solo cambia el código y correr con lo menos
posible.

## Opciones consideradas

1. Dockerfiles que solo funcionan con BuildKit (montajes de caché, heredocs).
2. Dockerfiles de varias etapas compatibles con el constructor clásico, con las dependencias en capas propias.
3. Imágenes construidas fuera de Docker (Cloud Native Buildpacks, Jib).

## Decisión

La opción 2. Las imágenes base se fijan una sola vez, en `compose.yaml`, y se pasan a los Dockerfiles como
argumentos de construcción: Temurin 25 sobre Alpine (el JDK para compilar, el JRE para correr), Node 26 sobre
Alpine para compilar el panel, nginx alpine-slim para servirlo, PostgreSQL 18 sobre Alpine y la imagen de Apache
Kafka. La compilación de Java resuelve cada dependencia solo a partir de los archivos `pom.xml`, antes de copiar el
código fuente, y la imagen de cada servicio se divide en capas de Spring Boot (dependencias, cargador, módulos
snapshot, aplicación). El panel instala desde el lockfile antes de copiar el código fuente. Los contenedores corren
con usuarios sin privilegios, cada uno con un límite de memoria y sin política de reinicio; la JVM dimensiona su
heap a partir del límite del contenedor.

## Consecuencias

- Las construcciones funcionan con o sin BuildKit; un cambio en el código reconstruye solo las últimas capas.
- Sin montajes de caché, cambiar un `pom.xml` o el lockfile vuelve a descargar las dependencias.
- Un solo Dockerfile sirve a los tres servicios de Java, que comparten sus capas de construcción.
