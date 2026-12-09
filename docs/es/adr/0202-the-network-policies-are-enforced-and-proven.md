# 202. Las políticas de red se hacen cumplir, y se prueban

[English](../../adr/0202-the-network-policies-are-enforced-and-proven.md) <!-- source: sha256 e0b52ca3ed9f8804 -->

- Estado: aceptada; modificada por [ADR 266](0266-the-chaos-experiments.md)
- Fecha: 3 de diciembre de 2026

## Contexto

El chart escribe una política de red para cada carga de trabajo (ADR 190): cada pod rechaza todo el tráfico salvo el
que nombra su política, los trabajos y los servicios solo llegan al servicio DNS y a sus dependencias, y el worker
entrega webhooks solo a direcciones públicas (ADR 170). Una política no hace nada en un clúster cuyo plugin de red no
la hace cumplir, y una política que nadie vio rechazar una conexión puede estar mal sin que nadie lo sepa. Los pods
propios del entorno, PostgreSQL, Kafka y la entrada (ADR 199, 201), necesitan sus propias políticas, y las del chart
necesitan nombrarlos.

## Opciones consideradas

1. Otro plugin de red instalado en el clúster en lugar del propio de kind, a partir de los manifiestos de un tercero.
2. El plugin propio de kind, kindnet, que hace cumplir NetworkPolicy desde kind v0.24, y pods que intentan las
   conexiones que las políticas abren y cierran, en cada ensayo.

## Decisión

La opción 2.

- **Las políticas del entorno.** PostgreSQL admite solo los pods del producto que lo usan (los trabajos de migración,
  la API, el worker y el simulador), y Kafka solo la API y el worker, cada uno en su propio puerto; el pod de la
  entrada es el único de fuera del release que llega al panel y a la API. Los valores del chart para el clúster
  (`deploy/chart/values-local.yaml`) nombran estos pods por sus etiquetas como los pares de las políticas del chart, y
  el servicio DNS, por las etiquetas de kind (los valores predeterminados del chart).
- **Probadas en cada ensayo** (el `policies` de `make test-cluster`), con pods de vida corta del namespace que intentan
  cada conexión y dicen a cuáles llegaron: uno que no es del producto llega a la entrada, pero ni a PostgreSQL, ni a
  Kafka ni a la API; uno con las etiquetas del worker llega a PostgreSQL, a Kafka y al simulador, pero ni a la API ni a
  una dirección privada en los puertos de los webhooks (el servidor de API del propio clúster).
- **Quitar una regla se detecta**: sin la regla que deja que la API llegue a la base de datos, la API no se queda
  arriba y `make cluster-up` la nombra: su conexión excedió el tiempo límite.

## Consecuencias

- Se muestra que un solo plugin, en un solo nodo, hace cumplir las políticas; otro plugin puede diferir en detalles que
  el ensayo no toca (el tráfico entre nodos, por ejemplo).
- Una regla que se agrega al chart o al entorno la cubre el ensayo solo si un pod la intenta: un par nuevo significa un
  destino nuevo en `policies`.
- La salida de los webhooks hacia direcciones públicas se muestra cerrada a las privadas; que se llegue a una dirección
  pública no se muestra, ya que el ensayo no depende de internet.
