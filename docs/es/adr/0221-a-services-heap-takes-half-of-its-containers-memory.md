# 221. El heap de un servicio toma la mitad de la memoria de su contenedor

[English](../../adr/0221-a-services-heap-takes-half-of-its-containers-memory.md) <!-- source: sha256 d5d94c2ef06a83fc -->

- Estado: aceptada; modifica [ADR 188](0188-what-each-image-carries-and-what-it-leaves-out.md); modificada por
  [ADR 261](0261-a-services-heap-takes-35-percent-of-its-containers-memory.md)
- Fecha: 4 de diciembre de 2026

## Contexto

Los tres servicios Java corren en contenedores con un límite de memoria, 768 MB en compose y en el chart, y la JVM
dimensionaba su heap a partir de ese límite: como mucho el 60 % de él
([ADR 188](0188-what-each-image-carries-and-what-it-leaves-out.md)). Con menos de 1.792 MB, la JVM elige su recolector
serial, y el heap crece desde una cuarta parte del límite hasta ese máximo cuando lo que guarda lo pide.

Al lado del heap, una JVM necesita memoria propia: el metaspace, el código compilado, las pilas de los hilos, las
estructuras del recolector y los búferes de sus librerías cliente. El contenedor también corre, al lado del servicio,
pequeñas JVM de la imagen, cada una con un heap de unos pocos megabytes: la comprobación de salud de compose, cada
pocos segundos, y, en el worker, el programa cliente de sus operaciones, que arrancan `make invariants`, `make demo` y
las demás operaciones ([ADR 188](0188-what-each-image-carries-and-what-it-leaves-out.md),
[ADR 203](0203-the-clusters-commands-and-the-deployment-rehearsal.md)).

El ensayo de las alertas ([ADR 213](0213-a-rehearsal-of-the-alerts-against-the-real-stack.md)) encontró el límite
demasiado cerca. El worker acababa de ponerse al día con los eventos que lo esperaban; `make invariants` arrancó su
programa cliente dentro del contenedor del worker, y el kernel mató el contenedor por su memoria (código de salida
137). Ningún servicio se reinicia por sí solo
([ADR 177](0177-containers-run-without-privileges-on-read-only-file-systems.md)), así que el worker se quedó caído.
Bajo el caos de `make test-stack`, al simulador lo habían matado de la misma forma, con 512 MB, antes de que su límite
pasara a ser de 768 MB.

## Opciones consideradas

1. Subir el límite de cada servicio, a 1 GB por ejemplo. El heap crece con el límite, así que solo el 40 % del
   aumento es espacio al lado de él; y el nodo del clúster y el runner del CI deben dar cabida a la suma de los
   límites.
2. Correr el programa cliente de las operaciones fuera del contenedor del worker: en un contenedor propio, o a través
   de la API. Otro acceso a las operaciones del worker y a su token, que el
   [ADR 178](0178-the-workers-operations-ask-for-a-token.md) mantiene dentro del worker.
3. Conservar los límites, y darle al heap la mitad de cada uno: 384 MB de 768, y 384 al lado de él.

## Decisión

La opción 3, en el punto de entrada de la imagen: `-XX:MaxRAMPercentage=50` para los tres servicios; el heap sigue
arrancando en una cuarta parte del límite. Los trabajos de migración, solos en sus contenedores y cortos, conservan su
propio 60 %.

Medido en un ensayo de las alertas con el nuevo reparto, en la pila de pruebas: al lado del heap, la JVM de la API tomó
hasta 244 MB, las de los workers hasta 169 MB y la del simulador hasta 136 MB. Los heaps de la API y del simulador se
quedaron cerca de la cuarta parte del límite con la que arrancan; los de los workers crecieron hasta entre 301 y 366 MB
mientras se ponían al día con los eventos que los esperaban. Al final, los contenedores de los workers ocupaban de 643
a 651 MB de 768, como lo cuenta Docker, y `make invariants` corrió en el contenedor del worker al lado de ellos. Con el
60 %, los heaps de los workers habrían podido crecer unos 75 MB más, y entrar en el espacio que necesitan las pequeñas
JVM.

## Consecuencias

- Un servicio cuyo heap se llena recolecta su basura más a menudo en vez de crecer más allá de 384 MB, y un heap que no
  puede contener lo que debe termina la JVM (`-XX:+ExitOnOutOfMemoryError`) con su propio error, y no con el del
  kernel.
- El ensayo de las alertas mide la memoria de cada contenedor al final de cada ronda, y antes y después de
  `make invariants`, y la anota en sus registros; un servicio que se detiene mientras corre `make invariants` se nombra
  con su código de salida.
- Ningún límite cambia: la pila de desarrollo, la pila de pruebas, el nodo del clúster y el CI conservan la misma
  memoria.
- El margen está medido, no probado para cualquier carga: al final del ensayo quedaban unos 120 MB al lado de los
  workers. Las pruebas de carga lo miden otra vez bajo su propia carga.
