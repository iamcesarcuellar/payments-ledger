# 244. Kafka de MSK, en una versión más antigua

[English](../../adr/0244-kafka-from-msk-at-an-older-version.md) <!-- source: sha256 7deb3ce90f2ef7c4 -->

- Estado: aceptada
- Fecha: 6 de diciembre de 2026

## Contexto

Cada hecho del libro mayor sale por Kafka, cuyos tópicos nunca vencen (ADR 78): una proyección se reconstruye a partir
de ellos. El producto corre Kafka 4.4.0. MSK, el Kafka administrado de AWS, ofrece hasta la 4.2 (su lista de versiones,
leída el 6 de diciembre de 2026).

## Opciones consideradas

1. Kafka 4.4 en el clúster, con el operador de Strimzi: la misma versión, y sus discos, sus réplicas y sus cambios de
   versión a cargo del producto.
2. MSK en la 4.2, con brókeres de un tamaño elegido.
3. MSK Serverless: no hay brókeres que elegir, pero solo admite las identidades propias de AWS, lo que pondría una
   librería de AWS dentro de los servicios (el ADR 238 la dejó por fuera).

## Decisión

La opción 2: MSK en la 4.2, en modo KRaft.

- **Clientes de una versión, brókeres de otra.** Kafka está hecho para que un cliente más nuevo hable con un bróker más
  antiguo, y lo que el producto le pide es antiguo: un productor idempotente, grupos de consumidores y tópicos que
  declaran sus propios servicios.
- **Solo por TLS y con un usuario** (ADR 238): la API tiene uno y el worker otro. MSK lee sus contraseñas de Secrets
  Manager (ADR 245).
- **Privado y cifrado**: sin dirección pública, en las subredes sin salida, abierto solo a los nodos, y sus discos con
  la clave del entorno.
- **Ningún evento se pierde con un bróker**: el tamaño de producción guarda tres réplicas de cada uno, y una escritura
  queda hecha cuando dos la tienen; el tamaño pequeño, dos y una. Una réplica que se quedó atrás nunca llega a ser
  líder.

## Consecuencias

- Nada de esto ha corrido contra un bróker de la 4.2: es lo primero que hay que probar, y probarlo no necesita ninguna
  cuenta de AWS.
- MSK documenta la terminación `.kraft` de una versión solo para la 3.7: `4.2.x.kraft` es un valor, que le toca
  confirmar al primer despliegue.
- Hasta que alguien escriba quién puede hacer qué, cualquiera de los dos usuarios puede hacer todo, como en el portátil
  cualquiera puede. El parámetro que lo cerraría, `allow.everyone.if.no.acl.found=false`, va después de esas reglas, o
  nadie podría escribirlas ([el despliegue](../operations/cloud-deployment.md)).
- Los tópicos nunca vencen y los discos de MSK no crecen por sí solos: hacerlos crecer es un apply.
