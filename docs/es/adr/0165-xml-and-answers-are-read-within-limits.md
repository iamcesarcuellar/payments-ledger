# 165. El XML del riel y del banco, y sus respuestas, se leen dentro de límites

[English](../../adr/0165-xml-and-answers-are-read-within-limits.md) <!-- source: sha256 45438e63bcd84644 -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

El libro mayor lee los mensajes XML del riel y los archivos del banco, y el simulador lee los del libro mayor. Los dos
parsers rechazaban un tipo de documento, las entidades externas y XInclude, lo que detiene los ataques conocidos de
entidades, pero no ponían límite a qué tan hondo se anida un documento ni a qué tan largo es; y los programas cliente
del riel y del banco leían cada respuesta entera en memoria. Una respuesta de unos pocos gigabytes, o un documento
anidado un millón de niveles, agotaría un servicio antes de que corriera cualquier comprobación de su contenido.

## Opciones consideradas

1. Dejar los valores por defecto de los parsers y confiar en el otro lado.
2. Un parser de streaming propio, con sus propios límites.
3. Conservar los parsers, con un máximo para la profundidad de un documento y para su longitud, y leer cada respuesta
   con un solo lector acotado.

## Decisión

Opción 3. Un documento anida como mucho 32 niveles (el mensaje más hondo que lee el producto anida más o menos una
docena), con el propio `jdk.xml.maxElementDepth` del JDK, y tiene como mucho 32 MiB de longitud, la del archivo más
largo. `BoundedBody` lee una respuesta hasta 1 MiB para un mensaje y 32 MiB para un archivo, y, cuando hay más, falla
sin seguir leyendo. Un documento que pasa un límite no se lee en absoluto, exactamente igual que uno que no está bien
formado. `XmlAttacksTest` prueba los ataques conocidos de XML (entidades externas, un tipo de documento externo,
entidades de parámetro, la expansión de entidades, XInclude) en los dos parsers, y los límites de profundidad y de
longitud.

## Consecuencias

- Un mensaje o un archivo que pasa un límite se rechaza como ilegible, y su intercambio falla como cualquier
  intercambio sin respuesta: se intenta de nuevo según su horario, y queda a la vista donde se sigue su operación.
- Los límites son constantes del código; un riel o un banco reales con archivos más largos necesitarían subirlos
  en un solo lugar.
