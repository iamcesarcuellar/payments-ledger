# 242. Una red con una sola entrada

[English](../../adr/0242-a-network-with-one-way-in.md) <!-- source: sha256 132d41aa2c64bd53 -->

- Estado: aceptada
- Fecha: 6 de diciembre de 2026

## Contexto

Los servicios hablan con la base de datos, con Kafka y entre sí; las personas llegan al panel y a la API; el worker
entrega webhooks a direcciones en internet, y los nodos le piden a AWS sus imágenes. Nada más tiene que ser alcanzable.
En el clúster local, las políticas de red dicen quién habla con quién (ADR 202); en una nube, la red misma también lo
dice.

## Opciones consideradas

1. Todo en subredes públicas, cerradas con grupos de seguridad: ningún gateway NAT que pagar, y a cada máquina la
   separa de internet una sola regla equivocada.
2. Los nodos y los datos en subredes privadas, con gateways NAT como salida.
3. Subredes privadas sin salida, y un endpoint privado para cada servicio de AWS: los webhooks necesitan una salida de
   todos modos.

## Decisión

La opción 2, con los datos aparte. Una VPC, y en cada zona tres subredes:

| Subred | Quién está ahí | Su salida |
| --- | --- | --- |
| Pública | el balanceador de carga y el gateway NAT | el gateway de internet |
| Privada | los nodos, y los pods, que tienen direcciones de la VPC | el gateway NAT |
| Datos | la base de datos y Kafka | ninguna |

Nada, salvo el balanceador de carga y los gateways NAT, tiene una dirección pública. Los grupos de seguridad permiten
estos caminos, por TCP, y una prueba los lee en el plan y rechaza cualquier otro (ADR 253); EKS agrega los suyos entre
los nodos y el plano de control, y hacia afuera de los nodos:

| Desde | Hacia | Puerto |
| --- | --- | ---: |
| las direcciones permitidas (`clients`) | el balanceador de carga | 443 |
| el balanceador de carga | la entrada del clúster, en los nodos | 30704 |
| los nodos | la base de datos | 5432 |
| los nodos | Kafka | 9096 |

Cada conexión de la red se registra, aceptada o no; el grupo en el que caería un recurso sin grupo está cerrado; y lo
que los nodos traen de S3, donde están las capas de las imágenes, no le paga al gateway NAT.

## Consecuencias

- Para la base de datos y Kafka, todos los pods de un nodo son uno solo, el nodo: cuál de ellos puede abrir una
  conexión les toca decirlo a las políticas de red del chart, que haría cumplir el plugin de red de EKS. Están
  demostradas en el clúster local, con otro plugin, y no aquí.
- El tamaño pequeño tiene un gateway NAT: si su zona falla, ningún nodo tiene salida. El tamaño de producción tiene uno
  en cada zona.
- Los webhooks salen desde las direcciones de los gateways NAT, que no cambian: un receptor puede permitirlos por
  dirección.
- Al plano de control del clúster se llega desde adentro, y desde las direcciones de quienes operan el producto
  (`operators.cidrs`).
