# 215. Telemetría sin datos personales

[English](../../adr/0215-telemetry-without-personal-data.md) <!-- source: sha256 1bbdbe277f59e0e8 -->

- Estado: aceptada; modifica [ADR 143](0143-the-full-stack-under-test-is-a-compose-profile.md)
- Fecha: 4 de diciembre de 2026

## Contexto

Los registros ya dejan por fuera los secretos y los datos personales, y una comprobación lo prueba después de cada
corrida de la pila (ADR 179). La telemetría es una segunda salida: los atributos de un span llevan la dirección de la
solicitud, que nombra billeteras, pagos y titulares; una etiqueta de una métrica, si alguna vez tomara un
identificador, lo llevaría a cada serie; y los registros también viajan al colector. Lo que los servicios le envían al
contenedor de observabilidad tiene que cumplir la misma regla que los registros.

## Opciones consideradas

1. Confiar en la revisión.
2. Quitar los atributos que se sabe que llevan identificadores, acotar las etiquetas en un catálogo, y buscar en todo
   lo que enviaron los servicios, antes de cualquier muestreo, los valores que usó una corrida.

## Decisión

La opción 2.

- **Los spans** nombran su ruta, nunca su dirección: `url.path`, `url.full`, `url.query`, `http.url` y `http.target`
  se quitan antes de exportar un span (`TelemetryConfiguration.ADDRESSES`). Las sentencias conservan su texto SQL con
  sus marcadores de posición, nunca los valores vinculados (ADR 9).
- **Las etiquetas** son las que lista el catálogo (`docs/operations/signals.md`), cada una con el máximo de valores que
  puede tomar; ninguna etiqueta nombra a una persona, una organización, un pago ni ninguna fila (ADR 208), y la
  comprobación de las series falla ante una etiqueta fuera del catálogo o por encima de su máximo (ADR 207).
- **La búsqueda.** En la pila de pruebas, el colector también escribe todo lo que recibe, antes de cualquier muestreo,
  en archivos dentro de su contenedor (`deploy/observability/otelcol-dump.yaml`): cada span con sus atributos, cada
  serie con sus etiquetas, cada registro. Después de las pruebas de la pila, la comprobación de los registros
  (`deploy/test/logs.sh`) busca en esos archivos con la misma lista con la que busca en los registros: los secretos de
  la pila, los tokens, las contraseñas, las cookies y los secretos que anotaron las pruebas, y los documentos y los
  números de cuenta bancaria de la base de datos de la pila. Falla si encuentra uno, y nombra el archivo y el lugar,
  nunca el valor. Cada uno de los tres archivos debe tener algo, y la búsqueda debe encontrar lo que se espera que
  esté ahí, los identificadores de las organizaciones que nombran los registros de los consumidores; de lo contrario,
  no habría podido leer los archivos, y no probaría nada.
- **Los archivos son protobuf de OTLP**, no JSON. En JSON llegaron a 2,1 GB en una corrida de las pruebas de la pila,
  todo codificado y escrito por el colector mientras corrían los servicios, en los cuatro procesadores del CI; protobuf
  son menos bytes que codificar, escribir y buscar, y conserva cada cadena tal como la envió el servicio, mientras que
  JSON escapa algunos caracteres, y un valor así escapado no se encontraría. En protobuf, los bytes alrededor de una
  cadena son los de la propia codificación y pueden ser letras o dígitos, así que un valor se busca como sus bytes,
  dondequiera que estén, y no como una palabra, como en los registros: lo que una corrida podría encontrar de más es un
  valor dentro de otro más largo, nunca un valor pasado por alto.

## Consecuencias

- Lo que dice la comprobación es que no encontró esos valores en lo que los servicios enviaron durante la corrida, no
  que ningún dato de una persona pudiera llegar nunca a una señal.
- Los archivos viven solo en el contenedor de la pila de pruebas y se van con él; la pila de desarrollo no los escribe.
- Un atributo o una etiqueta nuevos que lleven un identificador hacen fallar la búsqueda o la comprobación de las
  series en el mismo cambio.
