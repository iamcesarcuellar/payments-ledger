# 34. El riel de pagos inmediatos es un simulador de este repositorio: lo que es y lo que no es

[English](../../adr/0034-the-simulated-rail.md) <!-- source: sha256 a78fdcee50715380 -->

- Estado: aceptada; modificada por [ADR 247](0247-the-way-in-is-a-network-load-balancer.md) y [ADR 251](0251-two-sizes-by-their-values-alone.md)
- Fecha: 26 de noviembre de 2026

## Contexto

El dinero entra al libro mayor desde afuera por primera vez: el banco de un pagador envía un pago inmediato a una llave
de una de las billeteras del libro mayor. No se puede usar un riel real (necesita la participación de una institución y
no es lugar para datos sintéticos); aun así, el libro mayor debe enfrentar lo que hace un riel: un directorio de llaves,
plazos, respuestas que llegan dos veces o nunca, y una liquidación que no controla.

En Colombia, Bre-B es el sistema de pagos inmediatos interoperable del Banco de la República, en operación desde el
6 de octubre de 2025. Lo forman un directorio centralizado de llaves (DICE) y un mecanismo operativo de liquidación
(MOL), que liquida cada orden en bruto y en tiempo real con dinero del banco central. Bre-B tiene cinco tipos de llave:
el número del documento de identidad, el número de celular, el correo electrónico, un identificador alfanumérico (que
empieza por @ y que genera la institución) y el código del establecimiento de un comercio (que asigna la institución,
solo para comercios). Antes de confirmar, el pagador ve el nombre enmascarado del beneficiario. Una transferencia
inmediata no puede tardar más de 20 segundos ni pasar de 1.000 UVB; la UVB de 2026 vale COP 12.110
(Resolución 3488 de 2025 del Ministerio de Hacienda y Crédito Público), así que el límite de 2026 es COP 12.110.000.
Los códigos QR de Bre-B siguen EMV QRCPS en el modo presentado por el comercio (EMV® es una marca registrada en
EE. UU. y en otros países, y una marca no registrada en los demás. La marca EMV es propiedad de EMVCo, LLC.) y pueden
ser estáticos o dinámicos. Fuentes: banrep.gov.co, sus preguntas frecuentes sobre Bre-B y el documento técnico
«Bre-B: Sistema de Pagos Inmediatos Interoperado de Colombia» (febrero de 2026).

## Opciones consideradas

1. Reemplazar el riel dentro del libro mayor por una imitación en el mismo proceso.
2. Un simulador propio del repositorio, como un servicio aparte, que toma como modelo esa arquitectura pública.
3. El sandbox de un tercero, de alguna institución.

## Decisión

La opción 2, el servicio `rail-simulator`. Tiene participantes (uno por cada organización del libro mayor que lo usa,
más un participante externo simulado que envía los pagos de prueba), un directorio de llaves, transferencias que se
liquidan una por una, en bruto y de inmediato, con la posición de cada participante, devoluciones, un plazo de
20 segundos como máximo (se puede bajar) y un límite de COP 12.110.000 (se puede cambiar), y fallas simuladas que se
encienden con un clic. No es Bre-B: no implementa los anexos técnicos de Bre-B, no se conecta con nada real y no usa el
distintivo de Bre-B. Sus mensajes toman la estructura de ISO 20022 en versiones que eligió el simulador (ADR 39); nada
afirma que Bre-B use esos mensajes ni esas versiones. Sus códigos QR toman la estructura de EMV QRCPS con un
identificador propio (ADR 41): no son interoperables con las aplicaciones de pago reales, y el panel lo dice donde se
muestran.

El simulador y el libro mayor no comparten ninguna tabla ni código del dominio, y solo se hablan por HTTP. En el libro
mayor, el riel está detrás de una interfaz propia (`InstantPaymentRail`), con el simulador como su único adaptador. La
API propia del simulador (participantes, directorio, pagos del participante externo, fallas simuladas) no tiene
autenticación: es una herramienta de la pila local, a la que se llega en 127.0.0.1 y por el origen del panel.

## Consecuencias

- El libro mayor enfrenta de verdad las fallas de un riel, por la red, sin ninguna institución ni cuenta de por medio.
- Cada cifra, nombre y llave que pasa por él es sintético, y el README lo dice.
- Un segundo adaptador (otro simulador, o algún día un riel real) reemplaza una clase, no el módulo payments.
- Dos bases de código hablan los mismos mensajes: cada una escribe lo que envía y lee lo que recibe, así que un
  desacuerdo aparece como un mensaje rechazado, nunca como un defecto compartido.
- La API del simulador debe tener autenticación antes de correr en cualquier lugar que no sea un portátil.
