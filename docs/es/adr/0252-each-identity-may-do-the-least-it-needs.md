# 252. Cada identidad puede hacer lo mínimo que necesita

[English](../../adr/0252-each-identity-may-do-the-least-it-needs.md) <!-- source: sha256 298a87d5499b4ccd -->

- Estado: aceptada
- Fecha: 6 de diciembre de 2026

## Contexto

En AWS, quien toma una identidad toma lo que ella puede hacer: un pod que llegara al rol de una máquina con un comodín
se quedaría con la cuenta de AWS. Los servicios del producto ya tienen cada uno un rol en la base de datos, que no es
dueño de nada (ADR 176), y ningún privilegio en el clúster.

## Opciones consideradas

1. Roles con las políticas amplias de AWS: lo más rápido de escribir.
2. Un rol para cada servicio del producto, para usar con él Secrets Manager o Kafka.
3. Ninguna identidad para los servicios del producto, que no usan nada de AWS por su API, y lo mínimo para los demás.

## Decisión

La opción 3.

| Quién | Qué puede hacer |
| --- | --- |
| Los pods del producto | nada: no tienen identidad, y una máquina da la suya solo a un salto de distancia, donde no hay ningún pod |
| Los nodos | unirse al clúster y descargar imágenes |
| El plugin de red de los pods | darles a los pods sus direcciones, con una identidad propia |
| El plano de control del clúster | lo que pide EKS |
| MSK | leer los secretos de los dos usuarios de Kafka, nombrados uno por uno |
| Los servicios que entregan registros | usar la clave de los registros y escribir en una carpeta del bucket, solo para esta cuenta de AWS |
| Quienes operan el producto | administrar el clúster, con los roles de la cuenta de AWS que nombra `operators.roles`; haberlo creado no le da nada a nadie |

Ninguna declaración escrita aquí tiene un comodín, y ninguna identidad es un usuario con una clave que nunca vence. Una
regla lee el plan entero y rechaza las dos cosas, y cualquier política de AWS que no esté entre las cinco que toma este
entorno (ADR 253).

## Consecuencias

- Esas cinco políticas son de AWS: tienen comodines propios, y AWS puede cambiarlas.
- Las claves responden a la cuenta de AWS: a sus identidades les toca decir quién de su gente puede usar o borrar una.
- Quien aplica puede hacer casi todo: crear roles, redes y bases de datos. Ese rol es de la cuenta de AWS, y no se
  escribe aquí (ADR 255).
- El plugin de red corre en la red propia de la máquina, así que también podría tomar la identidad de la máquina.
