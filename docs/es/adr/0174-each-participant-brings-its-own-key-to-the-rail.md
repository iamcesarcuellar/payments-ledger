# 174. Cada participante le lleva al riel su propia clave

[English](../../adr/0174-each-participant-brings-its-own-key-to-the-rail.md) <!-- source: sha256 85e4f224736f1690 -->

- Estado: aceptada; modifica [ADR 42](0042-signed-rail-messages.md)
- Fecha: 2 de diciembre de 2026

## Contexto

La clave de cada participante con el riel era el HMAC-SHA256 de una sola raíz de firma, que tenían por igual
los servicios del libro mayor y el simulador (ADR 42). Quien tuviera la raíz podía firmar por cada participante,
pasado y futuro, y la raíz tenía que quedarse en la configuración de cada servicio mientras alguna clave
estuviera en uso.

## Opciones consideradas

1. Conservar las claves derivadas, y solo llevar la raíz a un almacén de secretos.
2. El riel emite la clave de cada participante cuando se inscribe, y la devuelve en su respuesta.
3. El libro mayor genera la clave de cada organización, la guarda cifrada (ADR 173) y se la da al riel una sola
   vez, en la inscripción, la única llamada entre ellos que no va firmada con la clave de ningún participante.

## Decisión

La opción 3. Antes de llamar al riel, el libro mayor genera 32 bytes aleatorios para la organización y los
guarda cifrados en `payments.rail_keys`, una fila por organización, para que, si el proceso se cae entre los
dos pasos, nunca se pierda una clave que el riel tomó. La inscripción lleva la clave, en Base64 apto para URL,
en `signingKey`; el simulador la guarda cifrada con su propia clave, y con ella firma y comprueba los mensajes
de ese participante. Una segunda inscripción de la misma referencia con otra clave se rechaza, así que quien
llame otra vez a la inscripción no puede reemplazar una clave que el riel tomó.

Las organizaciones inscritas antes conservan la clave que se derivó para ellas, que los dos lados todavía
calculan igual: la primera corrida de cada trabajo de migración la deriva una sola vez de la raíz antigua y la
cifra, y se niega a seguir sin la raíz antes que perder una clave. Después de eso, nada necesita la raíz, y
ningún servicio la recibe.

La opción 2 es como lo haría un riel real; en este repositorio el simulador es el riel, y su inscripción es una
llamada administrativa de la pila local, así que, si el libro mayor genera la clave, la respuesta del simulador
se queda como estaba.

## Consecuencias

- Ningún valor de ninguna configuración firma por más de un participante; la clave de un participante se
  descifra solo con la clave de la configuración de su propio lado.
- Un riel real emitiría y rotaría las claves con su propio procedimiento; el lado del libro mayor guardaría lo
  que recibiera en la misma tabla, cifrado.
- La inscripción del simulador, a la que solo llama el libro mayor, pide `signingKey`; su respuesta es la misma
  de antes, y ninguna respuesta del simulador lleva una clave.
