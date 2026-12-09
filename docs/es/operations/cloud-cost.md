# Lo que costaría la nube

[English](../../operations/cloud-cost.md) <!-- source: sha256 4e036c09975f9d36 -->

Una estimación, para quien considere desplegarlo, de lo que costaría el [entorno de la nube](cloud.md) en AWS, en
dólares estadounidenses, a los precios que AWS publica para todos. No es una cotización, y a nadie se le ha facturado:
el entorno nunca se ha aplicado. No incluye ni impuestos ni descuentos, y se apoya en lo que se
[supone](#lo-que-se-supone) de su uso.

<!-- cost-summary:start -->
| Tamaño | Al mes | Al día | Del mes, por uso |
| --- | ---: | ---: | ---: |
| Pequeño | USD 375,16 | USD 12,33 | USD 16,03 |
| Producción | USD 1.298,14 | USD 42,68 | USD 81,58 |
<!-- cost-summary:end -->

El tamaño pequeño es para una demostración, y un día es lo que costaría tenerlo encendido veinticuatro horas; el tiempo
que toma crearlo y borrarlo, que nadie ha medido, se suma a eso. La última columna es la parte del mes que depende de
cuánto se use el entorno; el resto es lo que cuestan sus recursos mientras están ahí, se usen o no.

## Cómo se calcula

`make cloud-cost` lo calcula y escribe las tablas de este documento sin una cuenta de AWS y, una vez descargadas las
herramientas del clúster y los proveedores de Terraform, sin red
([ADR 254](../adr/0254-the-cost-from-the-plan-and-public-prices.md)):

- **Lo que hay** sale de Terraform: el plan de cada tamaño, con el proveedor simulado de sus
  [pruebas](cloud.md#lo-que-se-comprueba). [deploy/cloud/pieces.mjs](../../../deploy/cloud/pieces.mjs) dice lo que AWS cobra
  por cada tipo de recurso; uno que no conozca es un error, y así nadie agrega un tipo de recurso sin decir lo que
  cuesta.
- **Los precios** salen de [las listas](#los-precios) que AWS publica para la región, que no piden una cuenta de AWS. El
  repositorio guarda solo los que se usan, en [deploy/cloud/prices.json](../../../deploy/cloud/prices.json), cada uno con
  el número de su fila (su SKU), el día en que entró en vigencia y la dirección de su lista. `make cloud-prices` los
  vuelve a tomar; las listas se quedan en la carpeta de compilación.
- **Cuánto se usa** se supone, en [deploy/cloud/assumptions.json](../../../deploy/cloud/assumptions.json).

Cualquiera puede repetirlo a mano: cada fila de abajo es una cantidad por un precio. `make lint` lo repite en cada
cambio ([análisis estático](../testing.md#análisis-estático)).

## El tamaño pequeño

<!-- cost-small:start -->
| Qué | Cuánto al mes | Precio de cada uno | Al mes |
| --- | ---: | ---: | ---: |
| **Nodos** |  |  | **127,17** |
| 2 máquinas `t3.large` | 1.460 horas | 0,0832 | 121,47 |
| Sus discos, de 20 GB | 40 GB al mes | 0,08 | 3,20 |
| Sus procesadores, por encima de su parte | 50 horas de procesador | 0,05 | 2,50 |
| **Kubernetes** |  |  | **73,00** |
| El plano de control | 730 horas | 0,10 | 73,00 |
| **Kafka** |  |  | **68,58** |
| 2 brókeres `kafka.t3.small` | 1.460 horas | 0,0456 | 66,58 |
| Sus discos, de 10 GB | 20 GB al mes | 0,10 | 2,00 |
| **Salida** |  |  | **36,95** |
| 1 puerta de enlace NAT | 730 horas | 0,045 | 32,85 |
| Una dirección pública para cada una | 730 horas | 0,005 | 3,65 |
| Lo que pasa por ellas | 10 GB | 0,045 | 0,45 |
| **PostgreSQL** |  |  | **25,66** |
| `db.t4g.small`, en una zona | 730 horas | 0,032 | 23,36 |
| Su disco | 20 GB al mes | 0,115 | 2,30 |
| **Entrada** |  |  | **24,16** |
| El balanceador de carga | 730 horas | 0,0225 | 16,43 |
| Una dirección pública en cada zona | 1.460 horas | 0,005 | 7,30 |
| Lo que transporta | 73 horas de unidad | 0,006 | 0,44 |
| **Registros** |  |  | **9,89** |
| Los del plano de control | 15 GB | 0,50 | 7,50 |
| Las conexiones de la red | 5 GB | 0,25 | 1,25 |
| Los de la base de datos | 1 GB | 0,50 | 0,50 |
| Los de Kafka | 1 GB | 0,50 | 0,50 |
| Guardados 7 días | 3,9 GB al mes | 0,03 | 0,12 |
| Las conexiones, guardadas 7 días | 1,2 GB al mes | 0,023 | 0,03 |
| **Claves y secretos** |  |  | **7,35** |
| Secretos | 10 secretos | 0,40 | 4,00 |
| Claves | 3 claves | 1,00 | 3,00 |
| Lo que se les pide | 100.000 solicitudes | 0,03 por cada 10.000 | 0,30 |
| Cuántas veces se leen | 10.000 solicitudes | 0,05 por cada 10.000 | 0,05 |
| **Tráfico** |  |  | **1,90** |
| Entre zonas, al salir de una y al entrar en la otra | 100 GB | 0,01 | 1,00 |
| Hacia internet | 10 GB | 0,09 | 0,90 |
| **Imágenes** |  |  | **0,50** |
| Lo que guarda el registry | 5 GB al mes | 0,10 | 0,50 |
| **Todo** |  |  | **375,16** |
<!-- cost-small:end -->

## El tamaño de producción

<!-- cost-production:start -->
| Qué | Cuánto al mes | Precio de cada uno | Al mes |
| --- | ---: | ---: | ---: |
| **Kafka** |  |  | **476,76** |
| 3 brókeres `kafka.m7g.large` | 2.190 horas | 0,204 | 446,76 |
| Sus discos, de 100 GB | 300 GB al mes | 0,10 | 30,00 |
| **PostgreSQL** |  |  | **299,68** |
| `db.m9g.large`, en dos zonas | 730 horas | 0,366 | 267,18 |
| Su disco, en cada zona | 100 GB al mes | 0,23 | 23,00 |
| Sus copias, más allá de lo gratuito | 100 GB al mes | 0,095 | 9,50 |
| **Nodos** |  |  | **232,75** |
| 3 máquinas `m7i.large` | 2.190 horas | 0,1008 | 220,75 |
| Sus discos, de 50 GB | 150 GB al mes | 0,08 | 12,00 |
| **Salida** |  |  | **111,75** |
| 3 puertas de enlace NAT | 2.190 horas | 0,045 | 98,55 |
| Una dirección pública para cada una | 2.190 horas | 0,005 | 10,95 |
| Lo que pasa por ellas | 50 GB | 0,045 | 2,25 |
| **Kubernetes** |  |  | **73,00** |
| El plano de control | 730 horas | 0,10 | 73,00 |
| **Registros** |  |  | **42,40** |
| Los del plano de control | 30 GB | 0,50 | 15,00 |
| Las conexiones de la red | 50 GB | 0,25 | 12,50 |
| Los de la base de datos | 10 GB | 0,50 | 5,00 |
| Guardados 90 días | 133 GB al mes | 0,03 | 3,99 |
| Las conexiones, guardadas 90 días | 148 GB al mes | 0,023 | 3,40 |
| Los de Kafka | 5 GB | 0,50 | 2,50 |
| **Entrada** |  |  | **31,76** |
| El balanceador de carga | 730 horas | 0,0225 | 16,43 |
| Una dirección pública en cada zona | 2.190 horas | 0,005 | 10,95 |
| Lo que transporta | 730 horas de unidad | 0,006 | 4,38 |
| **Tráfico** |  |  | **19,00** |
| Entre zonas, al salir de una y al entrar en la otra | 1.000 GB | 0,01 | 10,00 |
| Hacia internet | 100 GB | 0,09 | 9,00 |
| **Claves y secretos** |  |  | **10,05** |
| Secretos | 10 secretos | 0,40 | 4,00 |
| Claves | 3 claves | 1,00 | 3,00 |
| Lo que se les pide | 1.000.000 solicitudes | 0,03 por cada 10.000 | 3,00 |
| Cuántas veces se leen | 10.000 solicitudes | 0,05 por cada 10.000 | 0,05 |
| **Imágenes** |  |  | **1,00** |
| Lo que guarda el registry | 10 GB al mes | 0,10 | 1,00 |
| **Todo** |  |  | **1.298,14** |
<!-- cost-production:end -->

## Lo que más pesa

Las tres piezas que más pesan en cada tamaño, y lo que haría más barata a cada una, a qué precio en otras cosas. Un
compromiso con AWS no se cuenta: es un descuento.

<!-- cost-heaviest:start -->
| Tamaño | Pieza | Al mes | Del total | Qué la haría más barata |
| --- | --- | ---: | ---: | --- |
| Pequeño | Nodos | USD 127,17 | 34 % | Tres máquinas `t3.medium` en lugar de dos `t3.large`: USD 30,37 menos. |
| Pequeño | Kubernetes | USD 73,00 | 19 % | Nada, salvo apagarlo: el plano de control tiene un solo precio, sea cual sea su tamaño. |
| Pequeño | Kafka | USD 68,58 | 18 % | Un Kafka en el clúster, como en el portátil: con una sola copia de cada evento y sin nadie en AWS que lo cuide. |
| Producción | Kafka | USD 476,76 | 37 % | Los brókeres del tamaño pequeño, `kafka.t3.small`: USD 346,90 menos, con un procesador compartido. |
| Producción | PostgreSQL | USD 299,68 | 23 % | Una zona en lugar de dos: USD 133,59 menos, y la mitad del disco; una zona que fallara detendría los pagos hasta que se restaurara una copia en otra. |
| Producción | Nodos | USD 232,75 | 18 % | Máquinas Arm, `m8g.large`: USD 24,18 menos; las imágenes se construyen para x86-64 y habría que construirlas para las dos. |
<!-- cost-heaviest:end -->

## Lo que se supone

Nada de esto se midió en AWS.

<!-- cost-assumptions:start -->
| Cada mes | Pequeño | Producción | Por qué |
| --- | ---: | ---: | --- |
| El tiempo que está encendido | 730 horas | 730 horas | El mes entero: las horas de un año, entre doce. |
| Lo que se envía a internet | 10 GB | 100 GB | El pequeño, unas pocas personas mirando el panel. El de producción, un pago por segundo, de día y de noche (2,6 millones), con unos 40 kB de respuestas y de webhooks por cada uno. |
| Por las puertas de enlace NAT | 10 GB | 50 GB | Los webhooks, y lo que los nodos les piden a los servicios propios de AWS; las capas de las imágenes no van por ahí. |
| De una zona a otra | 50 GB | 500 GB | Lo que los servicios, la base de datos, Kafka y la observabilidad se dicen entre zonas. Se cobra donde sale y otra vez donde llega. |
| Las unidades de capacidad del balanceador de carga, en promedio | 0,1 | 1 | El mismo tráfico que lo que se envía a internet: unas pocas personas en el panel, o un pago por segundo. |
| Los procesadores de los nodos por encima de la parte que tiene una t3 | 50 horas de procesador | 0 horas de procesador | Los servicios de Java al arrancar, y dos versiones a la vez. Las máquinas del de producción tienen sus procesadores enteros. |
| Las copias de la base de datos, más allá de lo gratuito | 0 GB | 100 GB | Solo se cobra lo que pasa de lo que AWS da gratis; se toma que 35 días de cambios lo pasan en tanto como el disco. |
| Los registros del plano de control | 15 GB | 30 GB | Los cinco tipos, entre ellos la auditoría, que es la mayor parte. |
| Los registros de la base de datos | 1 GB | 10 GB | Las conexiones, las desconexiones y los errores. |
| Los registros de Kafka | 1 GB | 5 GB | Lo que sus brókeres dicen de sí mismos; los eventos no están ahí. |
| El registro de las conexiones de la red | 5 GB | 50 GB | Una línea por cada conexión, cada diez minutos, la hayan aceptado o no. |
| Las imágenes guardadas | 5 GB | 10 GB | Las de las herramientas y unas pocas versiones de las del producto. |
| Solicitudes a las claves | 100.000 solicitudes | 1.000.000 solicitudes | Cada vez que se abre algo cifrado: un disco, un Secret, un archivo de registros. |
| Solicitudes a los secretos | 10.000 solicitudes | 10.000 solicitudes | Terraform en cada cambio, y Kafka para sus usuarios. |
<!-- cost-assumptions:end -->

## Lo que no se incluye

- **Impuestos**: las listas vienen sin ellos.
- **Soporte**: cualquiera de los planes que vende AWS.
- **Descuentos**: compromisos, créditos y lo que AWS da gratis cada mes.
- **El nombre**: el dominio y su zona en Route 53.
- **Lo que es de la cuenta de AWS** y no del producto ([ADR 255](../adr/0255-what-belongs-to-the-account.md)): el
  registro de quién hace qué en ella, sus alarmas y el bucket que guarda el estado de Terraform.
- **Crecimiento**: los discos tienen el tamaño que dicen los valores, y las claves, una versión, a la que la rotación
  de cada año le suma otra.
- **Las personas** que se encargarían de él.

## Los precios

<!-- cost-prices:start -->
| Lista, tal como estaba el 6 de diciembre de 2026 | Publicada |
| --- | --- |
| [AWSDataTransfer](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AWSDataTransfer/20261119105841/us-east-2/index.csv) | 19 de noviembre de 2026 |
| [AWSELB](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AWSELB/20261125185832/us-east-2/index.csv) | 25 de noviembre de 2026 |
| [AWSSecretsManager](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AWSSecretsManager/20261125150145/us-east-2/index.csv) | 25 de noviembre de 2026 |
| [AmazonCloudWatch](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AmazonCloudWatch/20261125150240/us-east-2/index.csv) | 25 de noviembre de 2026 |
| [AmazonEC2](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AmazonEC2/20261203190139/us-east-2/index.csv) | 3 de diciembre de 2026 |
| [AmazonECR](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AmazonECR/20261203144204/us-east-2/index.csv) | 3 de diciembre de 2026 |
| [AmazonEKS](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AmazonEKS/20261111153557/us-east-2/index.csv) | 11 de noviembre de 2026 |
| [AmazonMSK](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AmazonMSK/20261126175202/us-east-2/index.csv) | 26 de noviembre de 2026 |
| [AmazonRDS](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AmazonRDS/20261202142257/us-east-2/index.csv) | 2 de diciembre de 2026 |
| [AmazonS3](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AmazonS3/20261129213300/us-east-2/index.csv) | 29 de noviembre de 2026 |
| [AmazonVPC](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AmazonVPC/20261204192521/us-east-2/index.csv) | 4 de diciembre de 2026 |
| [awskms](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/awskms/20261125150214/us-east-2/index.csv) | 25 de noviembre de 2026 |
<!-- cost-prices:end -->
