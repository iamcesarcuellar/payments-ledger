# 241. La región es Ohio

[English](../../adr/0241-the-region-is-ohio.md) <!-- source: sha256 8c6d6cf0c2dc8a67 -->

- Estado: aceptada
- Fecha: 6 de diciembre de 2026

## Contexto

Las personas que usarían el producto están en Colombia, donde AWS no tiene región. Lo lejos que está la región se le
suma a cada respuesta; lo que cobra es toda la factura; y debe ofrecer cada servicio del entorno (ADR 240), en tres
zonas.

| Región | Desde Medellín | Desde Bogotá | Un bróker de Kafka, por hora |
| --- | ---: | ---: | ---: |
| Ohio (`us-east-2`) | 89 ms, a Columbus | 103 ms | USD 0,204 |
| Virginia (`us-east-1`) | 91 ms, a Washington | 126 ms | USD 0,204 |
| México (`mx-central-1`) | 115 ms, a Ciudad de México | no se consultó | USD 0,214 |
| São Paulo (`sa-east-1`) | 144 ms, a São Paulo | no se consultó | USD 0,325 |

Los tiempos son los de ida y vuelta entre esas ciudades que publicó WonderNetwork el 6 de diciembre de 2026, entre
máquinas suyas y no de AWS. Los precios son de un bróker `kafka.m7g.large`, la pieza que más pesa en el tamaño de
producción, en la lista pública de AWS del 26 de noviembre de 2026.

## Opciones consideradas

1. Virginia, la región más antigua y la que tiene más zonas, seis.
2. Ohio, con tres zonas.
3. México, que la cuenta de AWS tiene que habilitar primero.
4. São Paulo, la de Suramérica.
5. La Local Zone de Bogotá, que es una extensión de Virginia.

## Decisión

La opción 2. Es la más cercana de las cuatro según esos tiempos, al precio más bajo, con las tres zonas que usa el
tamaño de producción. Virginia cuesta lo mismo y está igual de cerca desde Medellín; Ohio está más cerca desde Bogotá.

## Consecuencias

- La región y sus zonas son valores (`region`, `zones`); otra región cambia los precios, que son los de Ohio (ADR 254),
  y el archivo de las autoridades que firman el certificado de la base de datos.
- Cada respuesta lleva unos 90 ms o más de distancia desde Colombia, que nada aquí ha medido.
- Los datos estarían fuera de Colombia. Si una empresa puede guardarlos allí es una pregunta que le toca responder a
  ella misma.
- Lo que cambiaría la decisión: los servicios administrados de este entorno en la zona de Bogotá, o una región en
  Colombia.
