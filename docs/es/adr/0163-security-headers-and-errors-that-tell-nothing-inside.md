# 163. Encabezados de seguridad, y errores que no dicen nada del interior

[English](../../adr/0163-security-headers-and-errors-that-tell-nothing-inside.md) <!-- source: sha256 97eab2f552fd4417 -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

El servidor web del panel enviaba `X-Frame-Options`, `nosniff` y una política de referrer; la API, los valores por
defecto del framework. Ninguno de los dos tenía una política de seguridad de contenido, así que un script que
se colara en el panel podía cargar cualquier cosa y enviar cualquier cosa a cualquier parte. Algunos errores llevaban
las palabras del propio framework, que dicen cómo buscó el servicio una dirección, y el endpoint de salud abierto
listaba las partes de cada servicio.

## Opciones consideradas

1. Los mismos encabezados, desde el servidor web, para todo lo que está detrás de él.
2. Los encabezados de cada respuesta, desde quien la escribe: los del panel, desde su servidor web; los de la API,
   desde la API, para que la API los conserve sin importar cómo se llegue a ella; y errores con frases fijas.

## Decisión

Opción 2.

- El panel: una política que ejecuta solo sus propios archivos (`script-src 'self'`, `style-src 'self'`, sin código en
  línea, sin `eval`), se conecta solo a su propio origen, toma imágenes solo del propio panel o de `data:`, no tiene
  plugins y no se puede enmarcar; `nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: same-origin`, una política de
  permisos que apaga la cámara, el micrófono, la ubicación, el pago y las demás funcionalidades
  que el panel nunca usa, y las políticas de opener y de recursos del mismo origen. Sus menús se dibujan sin los
  elementos de estilo que inserta un menú modal, y la comprobación en el navegador falla ante cualquier rechazo de la
  política.
- La API: una política que no ejecuta nada (`default-src 'none'`, sin enmarcar), `nosniff`, `DENY`, `no-referrer`, la
  misma política de permisos y la política de recursos del mismo origen.
- Seguridad de transporte estricta, de un año y sin subdominios, solo en la respuesta a una solicitud que llegó
  por TLS: según la vio el servidor, o según lo dice un proxy de confianza que está delante (`X-Forwarded-Proto`). La
  duración en la API es un parámetro (`ledger.http.strict-transport.max-age`). El servidor web no dice su versión.
- Errores: cada problema lleva una frase fija, nunca el mensaje de una excepción, ni una clase, ni SQL,
  ni una ruta del servidor; una dirección a la que no responde ninguna operación dice solo que allí no hay nada. Un
  error inesperado queda en el registro con su traza y se responde con una frase. El endpoint de salud abierto dice
  solo `UP` o `DOWN` y los nombres de sus dos sondas, `liveness` y `readiness`; las partes de las que está hecho cada
  servicio son para las métricas.

## Consecuencias

- Un script inyectado en el panel no podría cargar otro script, ni enviar lo que lee a otro origen.
- La seguridad de transporte estricta necesita TLS delante, que agrega quien opere el producto de verdad; en el HTTP
  plano de la pila local nunca se envía.
- Un cuerpo rechazado por su longitud antes de que corran los filtros de seguridad lleva él mismo `nosniff`.
