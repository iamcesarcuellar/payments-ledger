# 199. Un PostgreSQL y un Kafka propios del entorno

[English](../../adr/0199-one-postgresql-and-one-kafka-of-the-environments-own.md) <!-- source: sha256 bf6dc3dd31a7dce3 -->

- Estado: aceptada; modificada por [ADR 262](0262-three-brokers-and-the-copies-of-an-event.md),
  [ADR 263](0263-strimzis-operator-runs-the-three-brokers.md) y [ADR 266](0266-the-chaos-experiments.md)
- Fecha: 3 de diciembre de 2026

## Contexto

El chart da por sentados la base de datos y Kafka, por sus direcciones y los Secrets de sus credenciales (ADR 190): un
entorno real traería los suyos, operados por quien lo opera. El entorno local no tiene ninguno que nombrar, y debe
levantar el mismo PostgreSQL y el mismo Kafka que corre la pila de desarrollo, sin nada que pida una cuenta, una
suscripción o una clave de licencia, y perderlos con el clúster.

## Opciones consideradas

1. Los charts que publican terceros para PostgreSQL y Kafka.
2. Un operador de Kubernetes para cada uno: uno para PostgreSQL, Strimzi para Kafka.
3. Un StatefulSet para cada uno, escrito en los módulos propios del entorno, con las imágenes y los parámetros que fija
   `compose.yaml`.

## Decisión

La opción 3: los módulos `postgresql` y `kafka` de `deploy/terraform/modules`, dependencias del entorno, nunca del
chart.

- **Una sola instancia de cada uno**, sin réplica y sin copia de seguridad, con sus datos en un volumen del clúster
  (el almacenamiento local de kind), que se va con el clúster.
- **Como los corre compose.** Las imágenes que fija `compose.yaml`, cargadas en el nodo (ADR 200), y sus parámetros,
  leídos de él: PostgreSQL 18.7 con los parámetros de compose, salvo sus conexiones (150 aquí, donde compose permite
  60, ya que el clúster corre varias réplicas de cada servicio); Kafka 4.4.0 en modo KRaft, con el bróker y el
  controlador en un solo proceso, con los parámetros de `x-kafka-environment` y la misma configuración de los
  registros. Cada uno corre sin root, con un sistema de archivos raíz de solo lectura y sus límites, bajo el nivel
  restringido de Pod Security del namespace.
- **Solo el producto llega a ellos.** Cada uno tiene una política de red que admite solo los pods del producto que lo
  usan (los trabajos de migración, la API, el worker y el simulador, para PostgreSQL; la API y el worker, para Kafka):
  cualquier otro pod se rechaza (ADR 202).
- **Con los nombres que les da compose**, `postgres` y `kafka`, para que los valores del clúster
  (`deploy/chart/values-local.yaml`) den las mismas direcciones que la pila de desarrollo.

## Consecuencias

- Una instancia de cada uno muestra que el producto se instala y corre contra ellos; no dice nada de las réplicas, la
  conmutación por error ni las copias de seguridad de una base de datos o de un bróker, que le corresponden a quien
  opera un entorno real. Kafka con varios brókeres no se muestra aquí.
- No se usan los charts de terceros ni sus imágenes, ni sus condiciones.
- Una versión nueva de PostgreSQL o de Kafka es una nueva fijación en `compose.yaml`, que toman por igual la pila de
  desarrollo, la pila de pruebas y el clúster local.
