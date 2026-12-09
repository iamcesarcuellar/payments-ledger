# 261. El heap de un servicio toma el 35 % de la memoria de su contenedor

[English](../../adr/0261-a-services-heap-takes-35-percent-of-its-containers-memory.md) <!-- source: sha256 c7afeeb88579d159 -->

- Estado: aceptada; modifica [ADR 221](0221-a-services-heap-takes-half-of-its-containers-memory.md)
- Fecha: 7 de diciembre de 2026

## Contexto

La mitad de la memoria de un servicio de Java era su heap, 384 MB de 768 (ADR 221): un margen medido
en el ensayo de las alertas, que le dejó a la carga volver a medirlo. Bajo la carga (ADR 257), a 300 solicitudes
por segundo, una de las dos instancias de la API ocupó 731 MB de sus 768. Su JVM cuenta 239 MB propios fuera del
heap (el código compilado y el metaspace), y el proceso ocupa más: las pilas de sus hilos, las tablas del
recolector y la memoria de sus librerías. Con una grabación de su propio trabajo agregada, a 800 por segundo, el
kernel mató las dos instancias (código de salida 137).

## Opciones consideradas

1. Un límite mayor: los nodos del clúster, el runner del CI y cada pila cargan con la suma de los límites.
2. Un heap más pequeño, que se recolecta más seguido.
3. Un límite para cada parte fuera del heap: cada una tiene una opción propia, y una que se queda corta falla solo
   bajo carga.

## Decisión

La opción 2: `-XX:MaxRAMPercentage=35` para los tres servicios, 268 MB de 768. Una recolección completa
bajo la carga le dejó a la API entre 71 y 89 MB de objetos vivos, así que a un heap de ese tamaño
le sobra espacio.

## Consecuencias

- A 300 solicitudes por segundo, una instancia de la API ocupa como mucho 683 MB de sus 768, frente a los 731 que
  ocupaba ([medido](../performance/README.md#lo-que-pidieron-las-cifras)).
- El heap se recolecta más seguido. Las recolecciones de la generación joven tardan unos pocos milisegundos; una
  completa, unas pocas veces en una corrida de veinte minutos, detiene la instancia entre una décima y una quinta
  parte de segundo, y es la espera más larga que encuentra una solicitud.
- Lo que un servicio ocupa fuera de su heap es ahora la mayor parte de su memoria, y la carga lo mide
  en cada corrida: las cifras lo nombran (ADR 258).
