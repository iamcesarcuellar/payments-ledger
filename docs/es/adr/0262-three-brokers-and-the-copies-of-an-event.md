# 262. Tres brókeres, y las copias de un evento

[English](../../adr/0262-three-brokers-and-the-copies-of-an-event.md) <!-- source: sha256 990f26e595dfea9c -->

- Estado: aceptada; modifica [ADR 199](0199-one-postgresql-and-one-kafka-of-the-environments-own.md)
- Fecha: 7 de diciembre de 2026

## Contexto

Cada Kafka local era un solo bróker, así que nada de lo que el producto dice de un evento que Kafka confirmó
había pasado por la pérdida de un bróker, y ningún Kafka al que había llegado pedía TLS ni un usuario
(ADR 238, 244). Se puede perder un bróker sin perder un evento solo si cada evento está en más de uno, y si una
escritura no se confirma hasta que lo está.

## Opciones consideradas

1. Tres brókeres que también son controladores: tres procesos, lo mínimo que tiene las dos cosas.
2. Tres brókeres y tres controladores aparte: seis procesos, como los tiene un Kafka administrado.
3. Tres copias y una escritura confirmada en cuanto un bróker la tiene: más rápido,
   y un líder que se pierde se lleva lo que solo él tenía.

## Decisión

La opción 2, si se pide y apagada por defecto (`CLUSTER_NODES=3`, ADR 264), en la versión que ofrece la nube, 4.2
(aquí, 4.2.2): sobre ella corren los experimentos de caos (ADR 266). Un bróker de 4.4 sigue siendo
lo que levantan los demás comandos, entre ellos el de la carga.

| Parámetro | Valor | Por qué |
| --- | --- | --- |
| Copias de cada tópico | 3 | una en cada bróker |
| Copias que espera una escritura | 2 (`min.insync.replicas`), con `acks=all` | con un bróker perdido, los dos que quedan siguen recibiendo escrituras; con dos perdidos, los productores esperan en vez de escribir lo que tiene un solo bróker |
| Una copia que se quedó atrás, como líder | nunca (`unclean.leader.election.enable` en false, el valor por defecto del propio Kafka) | sería líder sin los eventos que le faltan |
| Quién se puede conectar | TLS, y un usuario y una contraseña para cada servicio, cada uno con las reglas que necesita | como el Kafka de la nube |

- **Dos, no una, y no tres.** Con una, el líder confirma solo, y su pérdida es la del evento; con tres,
  la pérdida de cualquier bróker detiene toda escritura.
- **Los controladores aparte.** Un bróker que se pierde no se lleva ningún voto del quórum, así que
  los experimentos que quitan brókeres (ADR 266) miden los brókeres.
- **Pequeños.** 1 GiB para un bróker, 384 MiB de él para su heap, y 512 MiB para un controlador,
  con volúmenes que mueren con el clúster. Con 768 MiB, el kernel mató un bróker en medio de un experimento:
  su JVM había tomado fuera de su heap más o menos lo mismo que dentro de él.

## Consecuencias

- Con un bróker de los tres fuera, el producto escribe y lee como antes; con dos, sus operaciones siguen,
  sus eventos esperan en la bandeja de salida, y nada se confirma.
- Los tópicos que usan las pilas locales conservan una copia: solo esta forma pide tres.
- Seis procesos de Kafka, y los dos del operador de Kubernetes, pueden tomar 5,1 GiB de la máquina:
  una corrida de esta forma es para un portátil con 24 GB, no para el runner del CI (ADR 268).
