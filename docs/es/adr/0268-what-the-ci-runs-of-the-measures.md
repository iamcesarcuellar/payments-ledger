# 268. Lo que el CI corre de las mediciones

[English](../../adr/0268-what-the-ci-runs-of-the-measures.md) <!-- source: sha256 51c430ae6f08e39d -->

- Estado: aceptada; modifica [ADR 203](0203-the-clusters-commands-and-the-deployment-rehearsal.md)
- Fecha: 7 de diciembre de 2026

## Contexto

La carga, los benchmarks y los experimentos de caos son comandos como cualquier otro, y uno que nadie corre
deja de funcionar sin que nadie lo sepa. Las máquinas del CI cambian de una ejecución a la siguiente (ADR 237):
una cifra medida ahí dice qué máquina le tocó. Tienen cuatro procesadores y 16 GB, y el conjunto entero tarda más
de una hora.

## Opciones consideradas

1. Nada: los comandos se corren a mano, en una máquina.
2. Las mediciones en el CI, con umbrales: un runner lento rompería un cambio que no es lento.
3. Una carga pequeña y un experimento corto dentro de los trabajos que hay, para ver que los comandos corren;
   lo que miden, sin que nada lo juzgue.

## Decisión

La opción 3.

| Dónde | Qué | Qué lo hace fallar |
| --- | --- | --- |
| `make test-web` (Panel) | diez solicitudes por segundo durante quince segundos, sobre la pila de pruebas que acaban de usar sus otras pruebas (`load.sh trial`) | el comando, o una comprobación del producto después de él: nunca lo que tardó algo |
| `make test-cluster` (Deployment rehearsal) | el experimento `relay` en el clúster de un nodo, con diez solicitudes por segundo durante cuarenta segundos | el comando, o una comprobación del dinero o de los eventos después de él |
| `make lint` (Static analysis) | los benchmarks, compilados; y las cifras de los documentos contra los datos guardados (ADR 258) | un benchmark que no compila, una cifra que los datos no dan |

Las dos cargas van en trabajos que terminan mucho antes que el más largo, para que una ejecución del CI
tarde lo que tardaba.

Lo que el CI no corre, y el comando que lo corre en una máquina:

| Qué | Comando |
| --- | --- |
| Los escenarios de la carga y sus escalones | `make load` |
| Los benchmarks | `make benchmarks` |
| Los experimentos, en tres nodos con tres brókeres, y si lo notarían | `make chaos` |
| La base de datos de vuelta a una copia de ella | `make chaos-restore` |

## Consecuencias

- Un cambio que rompe un comando de las mediciones se ve antes de que llegue a main; uno que hace más lento el
  producto, no.
- Ninguna cifra del CI se publica, ni se compara con las de un portátil.
- Los tres brókeres y los tres nodos se ejercitan solo cuando alguien los corre.
