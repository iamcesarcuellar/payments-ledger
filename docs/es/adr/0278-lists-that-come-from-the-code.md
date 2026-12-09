# 278. Las listas de los documentos que salen del código se escriben con un comando y se comprueban

[English](../../adr/0278-lists-that-come-from-the-code.md) <!-- source: sha256 9d7f918766ef08e1 -->

- Estado: aceptada; modifica [ADR 148](0148-static-analysis-every-warning-is-an-error.md)
- Fecha: 8 de diciembre de 2026

## Contexto

Los documentos nombraban 32 de las 53 variables de entorno que leen los servicios, no daban el intervalo de ningún
trabajo de fondo, no tenían una tabla de los permisos de cada rol, y describían los comandos en `make help`, en la
guía de la pila local y en la guía de las pruebas, cada uno con sus propias palabras.
Una lista escrita a mano está bien el día en que se escribe; la siguiente variable, trabajo, permiso o comando la deja
atrás, y nada lo dice.

## Opciones consideradas

1. Listas a mano, y una revisión antes de cada versión: la revisión encuentra lo que busca, y entre una y otra las
   listas se desvían.
2. Listas generadas enteras a partir del código: qué gobierna una variable, qué hace un trabajo y qué pasa cuando
   falla no están en el código en palabras que un lector pueda usar.
3. Listas en las que un comando escribe las columnas que tiene el código, y en las que las columnas que solo una
   persona puede escribir se conservan de una corrida a la siguiente; una comprobación que falla cuando el código y
   la lista difieren, o cuando a una fila le falta lo que escribe una persona.

## Decisión

La opción 3. `make reference` (`deploy/docs/reference.mjs`, Node sin paquetes en la imagen fijada, sin red) escribe,
entre sus marcas:

| Lista | Documento | Del código | A mano |
| --- | --- | --- | --- |
| `configuration` | `docs/operations/configuration.md` | cada variable que nombran los archivos de configuración o el código de los servicios, o que les dan compose, el chart, los valores del chart para el clúster local o una imagen: quién la lee, el parámetro que da, su valor por defecto y quién la define | qué gobierna |
| `jobs` | `docs/operations/jobs.md` | cada trabajo programado: dónde corre, cada cuánto, y el parámetro de su intervalo | qué hace, y qué pasa cuando falla |
| `permissions` | `docs/api/README.md` | cada permiso con su descripción, los roles que lo tienen, y si un token lo puede tener | nada |

Y copia las palabras de `make help` en `docs/commands.md`, cuya agrupación se escribe a mano. `make lint`
(`reference`) falla cuando una lista no es lo que da el código, cuando a una fila le faltan sus palabras a mano,
cuando un comando de `make help` no está exactamente una vez en `docs/commands.md`, cuando un documento nombra un
comando que el Makefile no tiene, cuando un tópico o un tipo de evento de `EventCatalog` no está en
`docs/events/README.md` con su versión y su tópico, cuando un tablero no está en `docs/operations/observability.md`,
y cuando ninguna cadena de enlaces lleva de `docs/README.md` a un documento.

De un secreto se dice que existe, y para qué sirve; su valor nunca se escribe, y el valor por defecto de un secreto se
escribe como tal.

## Consecuencias

- Una variable, un trabajo, un permiso, un comando, un evento o un tablero nuevos no pasan `make lint` hasta que su
  lugar los dice, y un documento nuevo no pasa hasta que el índice, o un documento al que llega el índice, lo enlaza.
- El script lee el código por patrones, como lo hace `make diagrams` (ADR 273): el relaxed binding de Spring,
  `${NAME:default}`, `@Scheduled` y `@ConditionalOnProperty`. Una variable que el código lee de una forma que el
  script no conoce queda por fuera, y una clase del módulo compartido que lee el entorno por sí misma lo hace fallar
  hasta que al script se le dice qué servicio la corre.
- Lo que escribe una persona, lo que gobierna una variable o lo que hace un trabajo, todavía puede estar mal; la
  comprobación solo ve que está ahí.
