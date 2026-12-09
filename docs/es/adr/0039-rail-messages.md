# 39. Mensajes del riel con la estructura de ISO 20022, escritos por código propio, y ningún esquema en el repositorio

[English](../../adr/0039-rail-messages.md) <!-- source: sha256 7c070bdf3e2b6d0a -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

El libro mayor y el riel simulado necesitan un formato de mensajes con identificadores, estados y códigos de motivo
claros. ISO 20022 define mensajes así y publica sus esquemas.

## Opciones consideradas

1. Mensajes JSON de diseño propio.
2. La estructura de ISO 20022, generada a partir de los esquemas oficiales con una herramienta de enlace de datos
   (JAXB), con los esquemas en el repositorio.
3. La estructura de ISO 20022 en versiones que elige el simulador, escrita y leída a mano con la API de XML del JDK.

## Decisión

La opción 3, en XML. La orden es un pacs.008.001.08; la respuesta del participante, la confirmación de liquidación del
riel y sus rechazos son pacs.002.001.10; la devolución es un pacs.004.001.09; la consulta de estado es un
pacs.028.001.03. Las versiones son una elección propia del simulador: nada aquí afirma que algún riel real use estos
mensajes o estas versiones. Los motivos de rechazo vienen de la lista de códigos externos de ISO 20022
ExternalStatusReason1Code, con estos significados: AC03 InvalidCreditorAccountNumber (la llave no es una billetera del
participante), AC04 ClosedAccountNumber (billetera cerrada), AM02 NotAllowedAmount (pasa del límite o no es positivo),
AM03 NotAllowedCurrency (no es COP), AM05 Duplication (un identificador ya usado con otro contenido), AB05
TimeoutCreditorAgent (el participante no respondió a tiempo), AB06 TimeoutInstructedAgent (el riel no terminó a
tiempo) y MS03 NotSpecifiedReasonAgentGenerated (cualquier otra cosa). El motivo de una devolución viaja como un código
propio del riel simulado. La llave va en el proxy de la cuenta del acreedor, con un tipo propio; la referencia del QR,
en la información estructurada de la remesa. Los montos van en unidades mayores con dos decimales.

Cada lado escribe solo lo que envía y lee solo lo que necesita; los analizadores rechazan las declaraciones de tipo de
documento y las entidades externas. Ningún archivo de esquema oficial entra al repositorio ni a ninguna imagen: los
esquemas que publican otros no se redistribuyen aquí.

## Consecuencias

- Sin generación de código y sin esquemas de terceros en el repositorio; los mensajes son pequeños y se pueden revisar.
- El XML escrito a mano se puede apartar de los esquemas oficiales sin que nadie lo note: se debe validar contra ellos,
  con archivos de esquema que obtiene quien corre la comprobación y que se guardan fuera del repositorio.
- Pasar a otras versiones significa editar dos escritores y lectores pequeños en cada lado.
