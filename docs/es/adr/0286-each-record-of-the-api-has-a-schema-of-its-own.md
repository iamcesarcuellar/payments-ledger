# 286. Cada record que la API lee o responde tiene su propio esquema en el documento OpenAPI

[English](../../adr/0286-each-record-of-the-api-has-a-schema-of-its-own.md) <!-- source: sha256 415cbd3cfa0fb0a2 -->

- Estado: aceptada
- Fecha: 9 de diciembre de 2026

## Contexto

springdoc genera el documento OpenAPI a partir de los controladores
([ADR 142](0142-contracts-live-in-the-repository-and-are-compared-with-main.md)): nombra el esquema de un record con el
nombre simple del record y guarda un solo esquema por nombre. Cinco pares de records tenían el mismo nombre y otros
campos, y cada par compartía un esquema: el titular de una cuenta de destino y el titular de una billetera, los destinos
de la captura de una reserva y la cuenta de destino de una dispersión, los totales de un asiento y los totales de una
cuenta, la proyección de los movimientos y las proyecciones de la salud del sistema, y las invariantes de la salud y la
respuesta propia de las invariantes. El documento describía un record de cada par con los campos del otro, mientras la
API respondía y leía los suyos. Otros dos pares tenían los mismos campos, el origen de un asiento y el de un movimiento,
y las comprobaciones de dos reportes, y compartían su esquema por casualidad. Y la operación que pone la cookie CSRF
mostraba, como parámetro obligatorio de la consulta, el token que Spring Security le da a su método, con un esquema de la
clase de Spring. Los módulos del dominio, donde viven los records y los controladores, no podían usar las anotaciones de
springdoc: solo las tenía el servicio de la API.

## Opciones consideradas

1. Renombrar los records en el código. El nombre del record en su propio paquete diría menos, para acomodarse al
   documento.
2. Darle al record que el documento no mostraba un nombre de esquema propio, con la anotación de springdoc
   `@Schema(name = ...)` a su lado.
3. El parámetro de springdoc que nombra cada esquema con el nombre completo de su clase. Cambiaría cada nombre del
   documento, y cada uno llevaría su paquete.

## Decisión

La opción 2. Las anotaciones (`swagger-annotations`, en la versión sobre la que está construido springdoc) son una
dependencia del módulo identity, del que depende cada módulo del dominio que sirve una parte de la API; el simulador, que
no depende de ninguno de ellos, no las recibe. El record que el documento no mostraba recibe un nombre propio:
`DestinationHolderResponse`, `CaptureDestinationRequest`, `EntryTotalResponse`, `MovementProjectionResponse` y
`HealthInvariantsResponse`, y para los dos pares con los mismos campos, `MovementOriginResponse` y
`SettlementCheckResponse`. El argumento del token CSRF queda oculto del documento con la anotación de springdoc
`@Parameter(hidden = true)`. El cambio del documento queda declarado en
[declared-changes.md](../api/declared-changes.md), con las palabras de oasdiff.

## Consecuencias

- El documento tiene 202 esquemas: siete más, y uno menos, el de la clase de Spring. Dos records nunca comparten uno.
- El documento dice lo que la API lee y responde. Un programa cliente generado antes a partir de él habría enviado los
  destinos de una captura con los campos de una cuenta bancaria, que la API rechaza, y habría leído campos que la API
  nunca respondió: el cambio corrige el documento, y nada de lo que hace la API cambió.
- Un record que toma el nombre simple de otro necesita un nombre propio en el documento.
