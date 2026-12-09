# 255. Lo que es de la cuenta de AWS

[English](../../adr/0255-what-belongs-to-the-account.md) <!-- source: sha256 723840bab5a6aeb7 -->

- Estado: aceptada
- Fecha: 6 de diciembre de 2026

## Contexto

Una cuenta de AWS aloja más de un producto, o lo hará. Parte de lo que mantiene seguro un entorno es de la cuenta: una
sola para todo lo que hay en ella, decidida una vez, y por personas distintas de las que despliegan un producto.

## Opciones consideradas

1. El entorno lo crea todo, también lo de la cuenta de AWS: dos productos se pelearían por ello, y borrar una
   demostración lo borraría.
2. Un segundo entorno en este repositorio, para la cuenta de AWS.
3. El entorno toma la cuenta de AWS como está, nombra lo que espera de ella y la deja por fuera.

## Decisión

La opción 3. Estas cosas son de la cuenta de AWS, y el entorno ni las crea ni las cambia:

| Qué | Por qué es de la cuenta de AWS |
| --- | --- |
| La organización de AWS, y los límites que les pone a sus cuentas | está por encima de cada producto |
| Las personas, su inicio de sesión y su segundo factor, y el rol que aplica | las personas trabajan en más de un producto |
| El registro de lo que todos hacen por la API de AWS (CloudTrail) | uno para toda la cuenta |
| Los detectores de amenazas y de parámetros mal configurados (GuardDuty, Security Hub, Config) | uno de cada uno para toda la cuenta |
| El presupuesto y sus alarmas | la factura es de la cuenta |
| Las cuotas | las comparte todo lo que hay en la cuenta |
| El dominio y su zona | tiene más nombres que este |
| El bucket del estado de Terraform | llega antes que el entorno, y le sobrevive (ADR 249) |

## Consecuencias

- El entorno pide algunas por su nombre: el número de la cuenta de AWS, los roles de quienes operan el producto, la zona
  del dominio y el bucket del estado. Terraform se niega a trabajar en cualquier otra cuenta de AWS.
- Lo que el entorno registra es lo que hacen sus propios recursos: el plano de control con su auditoría, quién se conecta
  a la base de datos, cada conexión de la red y del balanceador de carga, y el registro de Kafka. Quién leyó un secreto o
  usó una clave está en el registro de la cuenta de AWS, si tiene uno.
- Una factura que crece la encuentra la alarma de la cuenta de AWS, si tiene una: nada en el entorno crece por sí solo,
  pero el uso sí.
- Antes de un primer despliegue, una persona tiene que tener todo esto listo
  ([despliegue](../operations/cloud-deployment.md)).
