# 170. Los destinos del webhook nunca apuntan dentro de una red

[English](../../adr/0170-webhook-destinations-never-point-inside-a-network.md) <!-- source: sha256 f27ef9ac6eed55dc -->

- Estado: aceptada; modifica [ADR 81](0081-webhooks.md)
- Fecha: 2 de diciembre de 2026

## Contexto

Un miembro que gestiona los webhooks elige la dirección a la que llama el worker. Se aceptaba cualquier
dirección `http` o `https`, así que un destino podía apuntar al host de la base de datos, a un endpoint de
gestión, a la dirección de metadatos de una nube o a cualquier servicio de la red interna, y el worker lo
llamaría con cada evento: falsificación de solicitudes desde adentro. Comprobar la dirección una vez, cuando se
crea el destino, no basta: un nombre puede resolverse afuera en ese momento y adentro más tarde (DNS
rebinding), y una redirección puede enviar la llamada a cualquier parte.

## Opciones consideradas

1. Comprobar la dirección cuando se crea el destino.
2. Comprobarla cuando se crea y antes de cada intento, y luego dejar que el cliente HTTP resuelva el nombre otra
   vez: entre la comprobación y la conexión, el nombre puede cambiar.
3. Comprobarla cuando se crea, y en cada intento conectarse solo a las direcciones que la comprobación resolvió
   y aceptó en ese momento, sin seguir ninguna redirección.
4. Enviar cada llamada por un proxy que filtre la salida: infraestructura que este repositorio no corre.

## Decisión

La opción 3. `DestinationPolicy` rechaza cualquier dirección no especificada, de loopback, privada, compartida,
de enlace local, reservada, de multicast, de documentación o de benchmarks, en IPv4 y en IPv6, incluidas las
direcciones IPv4 que llevan las formas de IPv6 (mapeadas, NAT64, 6to4); y un nombre que no se resuelve, con la
misma respuesta. La API rechaza un destino así cuando se crea (`webhook-url-not-allowed`). El worker envía por
`WebhookTransport`, Apache HttpClient 5 con un resolutor de la política: se conecta solo a las direcciones que
la política acaba de comprobar, no sigue ninguna redirección, mantiene el intento completo, incluida la
resolución del nombre, dentro de su tiempo, y lee como mucho 64 KiB de la respuesta. El cliente del JDK se
reemplazó porque resuelve los nombres por su cuenta.

Una pila local debe llamar a receptores que están dentro de ella: el receptor de prueba del simulador y el
ejecutor de las pruebas de la pila. Los nombra en `ledger.webhooks.internal-receivers`, y un servicio que reciba
ese parámetro en cualquier lugar que no sea una pila local o las pruebas (`ledger.environment`, ADR 160) se
niega a arrancar.

El riel simulado sigue la misma regla en sus propias llamadas, pero al revés: entrega sus mensajes solo a los
hosts que nombra su configuración (`rail.participant-hosts`, el `api` de la pila). Una inscripción con una
dirección de entrega en cualquier otro host se rechaza, y a un participante inscrito antes de la regla no se le
entrega nada.

## Consecuencias

- No se puede usar un destino en la red propia de quien opera el producto: los receptores deben ser alcanzables
  en direcciones públicas.
- Los servicios propios de quien opera el producto que están en direcciones públicas no se distinguen del resto
  de internet: eso lo hace una política de salida de la red, que le corresponde a la infraestructura.
- `WebhookDestinationsTest` comprueba la clasificación, el rechazo al crear, un nombre que pasa a apuntar
  adentro entre la comprobación y el intento, los receptores nombrados, las redirecciones, el tiempo y el tamaño
  de una respuesta; `SimulatorDeliveriesTest` comprueba las inscripciones y las entregas del simulador.
