# 41. Códigos QR con la estructura del modo presentado por el comercio y un identificador propio del simulador

[English](../../adr/0041-qr-codes.md) <!-- source: sha256 872c318dd696d573 -->

- Estado: aceptada; modificada por [ADR 114](0114-the-names-of-the-api.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Los comercios muestran un código que los pagadores escanean: estático (solo la llave; el pagador escribe el monto) o
dinámico (la llave, un monto y una referencia que vuelve con el pago). Los códigos QR de Bre-B siguen la EMV QR Code
Specification for Payment Systems (EMV QRCPS) en el modo presentado por el comercio y pueden ser estáticos o dinámicos
(EMV® es una marca registrada en EE. UU. y en otros países, y una marca no registrada en los demás. La marca EMV es
propiedad de EMVCo, LLC.). El simulador nunca debe producir un código que una aplicación real tome por suyo.

## Opciones consideradas

1. Un contenido JSON dentro del código.
2. La estructura de EMV QRCPS con un identificador propio del simulador en la plantilla de la cuenta del comercio.
3. Los identificadores de un sistema de pagos real.

## Decisión

La opción 2. El contenido son objetos de datos con un identificador de dos dígitos, una longitud de dos dígitos y un
valor: 00 = «01»; 01 = «11» estático o «12» dinámico; 26, la plantilla de la cuenta del comercio, con
«SIM.PAYMENTSLEDGER» en su campo 00 y la llave en el campo de su tipo (01 documento, 02 celular, 03 correo electrónico,
04 alfanumérica, 05 código de comercio); 52, la categoría del comercio («0000» cuando no hay ninguna); 53 = «170»
(COP); 54, el monto (solo en los dinámicos, pesos con los centavos después de un punto); 58 = «CO»; 59, el nombre (hasta
25 caracteres, sin tildes); 60, la ciudad (hasta 15, Medellin de forma predeterminada); 62 con la referencia en su
campo 05 (solo en los dinámicos); y 63, el CRC-16 (polinomio 0x1021, valor inicial 0xFFFF) de todo lo anterior,
incluidos su propio identificador y su longitud, en cuatro dígitos hexadecimales en mayúsculas. El libro mayor entrega
el contenido (`GET /wallets/{walletId}/qr`); el panel dibuja la imagen y dice que el código funciona solo con el riel
simulado. El simulador decodifica un código, comprueba su CRC y lo paga; la referencia de un código dinámico llega al
libro mayor en la orden y se queda con el pago.

## Consecuencias

- Los códigos se ven y se leen como los códigos presentados por el comercio, y ninguna aplicación real puede pagarlos.
- Las referencias tienen de 1 a 25 letras, dígitos o guiones; a un código dinámico sin referencia se le genera una.
- Los correos electrónicos de más de 64 caracteres no pueden ser llaves, así que cada llave cabe en la plantilla.
