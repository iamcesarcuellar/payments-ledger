# 240. En la nube, el mismo chart sobre servicios administrados

[English](../../adr/0240-in-the-cloud-the-same-chart-on-managed-services.md) <!-- source: sha256 d67587d619abe3cf -->

- Estado: aceptada; modifica [ADR 197](0197-the-local-environment-described-in-terraform.md) y
  [ADR 198](0198-the-local-state-and-the-example-secrets.md)
- Fecha: 6 de diciembre de 2026

## Contexto

El producto corre en un portátil, en compose y en un clúster local (ADR 195). No estaba escrito dónde viviría en una
nube. No hay una cuenta de ninguna nube, así que no se puede crear nada: lo que se escriba tiene que valer la pena
leerlo, y estar comprobado, sin haberse aplicado. El entorno local ya tiene la mayor parte de lo que necesita una nube:
el chart (ADR 190), los cambios de versión (ADR 225), la observabilidad como código (ADR 217) y módulos de Terraform
hechos para usarse otra vez (ADR 197).

## Opciones consideradas

1. Un dibujo y algo de prosa: nada los comprueba.
2. Una máquina con compose: barata, y sin ninguno de los cambios de versión ni de las políticas de red que hay.
3. Los contenedores en el orquestador propio de AWS, ECS: una segunda forma de desplegar y de cambiar de versión, que
   habría que escribir y mantener.
4. El chart en el Kubernetes de AWS, EKS, con PostgreSQL y Kafka adentro, como en el clúster local: la nube se
   encargaría de las máquinas y de nada de los datos.
5. El chart en EKS, PostgreSQL de RDS (ADR 243) y Kafka de MSK (ADR 244).

## Decisión

La opción 5, en Terraform, al lado del entorno local: `deploy/terraform/environments/aws`, con diez módulos propios
(`aws-*`) y cuatro del entorno local (`product`, `entrance`, `observability` y `rollouts`), que ganaron unas pocas
variables. No se copia ningún código.

Se aplicaría en dos pasos, que se distinguen por una variable, `release`. Sin una versión publicada solo existe lo que
vive en AWS: la red, el clúster y sus nodos, la base de datos, Kafka, los secretos, el registry de imágenes y el
balanceador de carga. Las imágenes van a ese registry; luego una versión publicada nombra la versión y los digests de
las imágenes, y con ella existe todo lo que corre dentro del clúster.

## Consecuencias

- El entorno está descrito, validado, probado con un proveedor simulado (ADR 253) y con su costo estimado (ADR 254).
  Nunca se ha aplicado: no se creó ningún recurso y no se usó ninguna cuenta de AWS.
- Lo que comparten los dos entornos está demostrado en el portátil: el chart, sus migraciones, sus políticas de red,
  los cambios de versión, los tableros y las alertas. Lo que es solo de la nube está demostrado hasta donde llega un
  plan; [la nube](../operations/cloud.md) dice cuál es cuál.
- El producto aprendió a llegar a un Kafka por TLS con un usuario (ADR 238) y a migrar una base de datos cuyo
  administrador no es superusuario (ADR 239).
- El entorno del ADR 197 ya no es el único. Los secretos y el estado de un entorno que no es local, que el ADR 198 le
  dejaba a quien operara uno, los describen el ADR 245 y el ADR 249.
- Un clúster de Kubernetes es mucha máquina para una demostración: su plano de control es una de las tres piezas que
  más pesan en el tamaño pequeño ([el costo](../operations/cloud-cost.md)).
