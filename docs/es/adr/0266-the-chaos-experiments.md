# 266. Los experimentos de caos

[English](../../adr/0266-the-chaos-experiments.md) <!-- source: sha256 99c01a7cf7209e3d -->

- Estado: aceptada; modifica [ADR 199](0199-one-postgresql-and-one-kafka-of-the-environments-own.md) y
  [ADR 202](0202-the-network-policies-are-enforced-and-proven.md)
- Fecha: 7 de diciembre de 2026

## Contexto

El producto dice que su dinero sigue completo y que cada evento tiene un efecto cuando muere una de sus
piezas. La pila de pruebas mata algunas de ellas como parte de su conjunto de pruebas, con un bróker y un nodo,
y pasa o falla; no dice lo que vieron los programas cliente mientras tanto, cuánto tardaron los eventos en
ponerse al día, ni qué le pasa a un Kafka de varios brókeres.

## Opciones consideradas

1. Una herramienta de caos para Kubernetes, con su operador de Kubernetes, sus recursos y su tablero.
2. Experimentos propios: shell, sobre el clúster local que está arriba, con la carga que el producto
   ya tiene (ADR 256).
3. Pruebas unitarias de cada falla: existen, y no muestran todo junto.

## Decisión

La opción 2, `make chaos` y un comando para cada experimento (`make chaos-run EXPERIMENT=`). Cada uno dice su
hipótesis, hace pasar la carga por la entrada del clúster, quita una pieza, mide, y comprueba
una vez que la carga se ha detenido:

| Experimento | Lo que quita |
| --- | --- |
| `leader` | el bróker que es líder de una partición, con sus seguidores congelados un instante antes |
| `brokers` | otro bróker mientras el primero vuelve: queda uno solo durante 25 segundos |
| `relay` | una instancia de la API, con su publicador |
| `consumer` | el worker que aplica los eventos |
| `database` | PostgreSQL |
| `drain` | un nodo, en medio de un cambio de versión |

- **Lo que muere, muere como lo mata el kernel** (`SIGKILL`, sobre el propio proceso del contenedor):
  sin detención ordenada, sin volcar nada. Lo que se congela lo pausa el entorno de ejecución del nodo, como una
  máquina que deja de responder sin morir.
- **La carga es la de un programa cliente**: repite lo que no sabe cómo terminó, con la misma clave,
  hasta ocho veces.
- **Lo que se mide**: las operaciones que fallaron y hasta cuándo, la espera más larga sin ninguna
  respondida, cuánto tardaron los eventos en aplicarse, y las entregas repetidas.
- **Lo que se comprueba**: que se respondieron operaciones antes de la falla y después de ella,
  y que cada programa cliente tuvo su respuesta; que cada operación que respondió la API está en el libro mayor;
  las propias líneas del libro mayor y sus invariantes (ADR 257); y que cada evento que Kafka confirmó
  está en Kafka.
- **Los experimentos muerden**: rebajar las copias que necesita una escritura, o las confirmaciones que pide el
  publicador, una cosa a la vez, debe hacer fallar el experimento que lo notaría
  (`make chaos-bite BITE=replicas|acks`).

## Consecuencias

- Ninguna herramienta, ningún operador de Kubernetes y ningún privilegio salvo los del nodo,
  que el clúster ya tiene.
- Las mediciones son de una corrida de una máquina: un reinicio tarda lo que tarde su kubelet,
  y eso crece cuando el mismo contenedor se mata otra vez al poco tiempo.
- El conjunto tarda unos 35 minutos, en tres nodos: el CI corre un experimento corto en uno (ADR 268).
