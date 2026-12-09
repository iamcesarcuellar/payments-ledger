# 42. Cada mensaje entre el riel y el libro mayor se firma con un secreto compartido, uno por participante

[English](../../adr/0042-signed-rail-messages.md) <!-- source: sha256 68e2abef53546d39 -->

- Estado: aceptada; modificada por [ADR 174](0174-each-participant-brings-its-own-key-to-the-rail.md)
- Fecha: 26 de noviembre de 2026

## Contexto

El riel les entrega órdenes y avisos de liquidación a los participantes del libro mayor, y el libro mayor le envía al
riel devoluciones, solicitudes para registrar llaves y consultas. Un mensaje que nadie firmó, que firmó otro, o que
alguien interceptó y repitió más tarde nunca debe mover dinero. La sesión del panel no debe abrir nada en estos
endpoints. La pila local no tiene un almacén de secretos, y los participantes se inscriben sobre la marcha, uno por
organización.

## Opciones consideradas

1. TLS mutuo con un certificado por participante.
2. Un solo token de portador para todos los participantes.
3. HMAC-SHA256 de cada mensaje con un secreto por participante, un instante de firma y una ventana corta.

## Decisión

La opción 3.

- **Secretos.** El secreto de cada participante es el HMAC-SHA256 de una raíz de firma y de «participant:» seguido de
  su identificador, así que cada participante tiene el suyo y ninguno puede firmar por otro. Los dos servicios leen la
  raíz desde compose (`LEDGER_RAIL_SIGNING_SECRET`); su valor predeterminado es solo para la pila local. En cualquier
  otro entorno, el secreto de cada participante se emitiría en la inscripción y se guardaría en un almacén de
  secretos.
- **Las solicitudes** llevan `Rail-Participant`, `Rail-Timestamp` (segundos de Unix) y `Rail-Signature` (`v1=` y el
  Base64 apto para URL del HMAC) sobre «rail-v1», el participante, la marca de tiempo, el método, la ruta y el SHA-256
  en hexadecimal del cuerpo, uno por línea. **Las respuestas** llevan los mismos encabezados sobre «rail-v1-response»,
  el participante, su propia marca de tiempo, el estado HTTP, la firma de la solicitud y el SHA-256 de su cuerpo, así
  que una respuesta pertenece solo a su solicitud.
- **Rechazos.** Ningún lado acepta un mensaje, ni una respuesta, que no traiga una firma válida del participante
  esperado o que se haya firmado a más de 30 segundos de su propio reloj: 401 rail-signature-invalid. Una repetición
  dentro de la ventana es el mismo mensaje y no tiene un segundo efecto (ADR 36). Una respuesta que no pasa la
  comprobación se toma como si no hubiera respuesta.
- **Endpoints.** Los endpoints del libro mayor para el riel viven bajo `/rail/v1`, fuera del `/api` del panel, en una
  cadena de seguridad propia, sin sesiones ni CSRF; el servidor web del panel no los reenvía. Los endpoints del
  simulador para los participantes están bajo su propio `/rail/v1`.

## Consecuencias

- Los mensajes alterados, ajenos, vencidos o repetidos más tarde se rechazan antes de leerse.
- Los dos relojes deben coincidir dentro de la ventana; en un solo portátil, coinciden.
- Perder la raíz expone el secreto de cada participante: en cualquier entorno que no sea el local, va en un almacén de
  secretos.
