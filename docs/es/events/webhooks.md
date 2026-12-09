# Webhooks

[English](../../events/webhooks.md) <!-- source: sha256 582724fec69393b2 -->

Cómo el producto le cuenta a otro sistema lo que pasó, para quien escribe el receptor. Un webhook envía por HTTP los
eventos de los pagos, las devoluciones, los reembolsos, las dispersiones y la conciliación de una organización a una
dirección que ella elige, con cada solicitud firmada con un secreto que solo conocen el libro mayor y el receptor. El
cuerpo de cada solicitud es el evento exactamente como lo describe [Eventos](README.md).

## Destinos

Una organización envía sus eventos a destinos del webhook (`/api/v1/webhooks` en la API; Webhooks en el panel). Cada
uno tiene:

- una **URL**, `http` o `https`;
- una **descripción**;
- los **tipos** a los que se suscribe, entre los de los pagos, sus devoluciones, los reembolsos, las dispersiones y la
  conciliación: cada tipo de `ledger.payments.v1`, `ledger.payouts.v1` y `ledger.reconciliation.v1` del
  [catálogo](README.md#catálogo). Los movimientos y las reservas no se ofrecen;
- un **estado**: `active`, `paused` o `disabled`;
- un **secreto**, que se muestra una sola vez: cuando se crea el destino, y cada vez que se rota el secreto.

Rotar reemplaza el secreto de inmediato: cada entrega firmada después de la rotación usa el secreto nuevo, y el anterior
ya no sirve para verificarlas. Dale al receptor el secreto nuevo enseguida; un intento que rechace mientras tanto cuenta
como fallido y se vuelve a intentar con la serie de reintentos de siempre.

### Adónde puede apuntar un destino

Un destino es un receptor en internet. Su host debe resolverse, y solo a direcciones públicas: una dirección privada, de
loopback, de enlace local, compartida, reservada, de multicast o de documentación, entre ellas la dirección de metadatos
de una nube, o un nombre que se resuelva a una de ellas, se rechaza cuando se crea el destino
([webhook-url-not-allowed](../../api/problems.md#webhook-url-not-allowed)). Cada intento vuelve a verificar el host, en las
direcciones a las que su nombre se resuelve en ese momento, y se conecta solo a esas: no se llega a un nombre que, después
de creado el destino, pase a resolverse a una dirección dentro de la red. Las redirecciones no se siguen: una respuesta
`3xx` es un intento fallido, como cualquier respuesta fuera de `2xx`.

Una pila local nombra los receptores de dentro de ella a los que llama, en `ledger.webhooks.internal-receivers`: el
receptor de prueba del simulador y el ejecutor de las pruebas de la pila. Solo una pila local o las pruebas pueden nombrar
uno (`ledger.environment` en `local` o `test`); un servicio que reciba ese parámetro en cualquier otro lugar se niega a
arrancar.

## Entregas

- **Una por evento y destino.** El consumidor `webhooks` del worker crea una entrega para cada destino activo suscrito al
  tipo del evento, una sola vez, sin importar cuántas veces le llegue el evento.
- **Envío.** Un trabajo envía cada entrega fuera de toda transacción de la base de datos: el intento completo, con la
  conexión y la respuesta, dura como mucho 5 segundos, y no lee más de 64 KiB del cuerpo de la respuesta, que descarta.
  Una respuesta 2xx la entrega; cualquier otra respuesta, o ninguna a tiempo, es un intento fallido.
- **Lo que muestra un intento.** Un intento que recibió respuesta muestra el estado y cuánto tardó: `delivered` o
  `http_error`. Uno que no la recibió, ya sea porque se rechazó la conexión, se acabó el tiempo o la dirección resultó
  estar dentro de la red, muestra `unreachable`, sin estado, sin duración y sin motivo: un destino que falla no dice nada
  sobre qué escucha dónde. El registro del worker guarda el motivo, para quien opera el servicio.
- **Reintentos.** Un intento fallido se repite después de 5 segundos, y luego después de 10, 20 y 40 segundos: cinco
  intentos en total. Cuando se acaban, la entrega queda fallida.
- **Desactivación.** Después de 3 entregas fallidas seguidas, el sistema desactiva el destino y dice por qué: su
  `disabledReason` es `consecutive_failures`.
- **En pausa.** Un destino en pausa no recibe entregas nuevas; las que ya esperan se quedan hasta que se reanude. Los
  eventos que el consumidor `webhooks` del worker aplica mientras el destino está en pausa nunca se le entregan, ni
  siquiera cuando se reanuda.
- **Desactivado.** Un destino desactivado no recibe entregas nuevas, y las que esperan terminan fallidas. Un intento que
  estaba en curso cuando se desactivó queda anotado en su entrega: la entrega queda entregada si ese intento la entregó,
  y sigue fallida si no.
- **Reenvío.** Una entrega de un destino activo se puede enviar otra vez a mano, sea cual sea el estado al que llegó: un
  intento, de inmediato, y la entrega termina como diga ese intento (una entrega entregada que se reenvía sin éxito queda
  fallida). Un reenvío que se pide mientras hay un intento en curso se hace de todos modos, aunque ese intento fuera el
  último de la serie.

La serie de reintentos sale de `ledger.webhooks.max-attempts` (5, contando el primer intento),
`ledger.webhooks.first-retry` (5 segundos), `ledger.webhooks.backoff-multiplier` (2: cada espera dobla la anterior) y
`ledger.webhooks.max-retry-wait` (lo más que puede crecer una espera); el tiempo límite, de `ledger.webhooks.timeout`
(5 segundos); lo más que se lee del cuerpo de una respuesta, de `ledger.webhooks.max-response-bytes` (65.536); y la
desactivación, de `ledger.webhooks.disable-after` (3).

Los webhooks se entregan al menos una vez, firmados y sin un orden particular. El mismo evento puede llegar más de una
vez: una respuesta que se pierde o llega demasiado tarde hace fallar el intento, y la entrega se envía otra vez; una
entrega también se puede reenviar a mano. Los eventos también pueden llegar en desorden: un reintento o un reenvío llega
después de eventos que pasaron más tarde. Por eso un receptor debe ser idempotente según el identificador del evento,
`Ledger-Event-Id` (el `id` del sobre). Cada cuerpo lleva el estado completo de su pago, devolución, reembolso o
dispersión después del cambio, y los estados solo avanzan (el ciclo de vida de cada familia está en
[Eventos](README.md#cuerpos)), así que un receptor puede quedarse con el estado más avanzado que haya visto de cada
operación e ignorar uno que llegue detrás de él.

## La solicitud

Cada intento es un `POST` a la URL del destino:

```http
POST /hooks/ledger HTTP/1.1
Host: receiver.example
Content-Type: application/json
Ledger-Event-Id: 01a20e15-e300-7e07-b6d4-0f8a3c92e15b
Ledger-Event-Type: payment.completed
Ledger-Timestamp: 1795532646
Ledger-Signature: v1=<HMAC-SHA256 in lowercase hexadecimal, 64 characters>

{"id":"01a20e15-e300-7e07-b6d4-0f8a3c92e15b","type":"payment.completed","schemaVersion":1,"occurredAt":"2026-11-24T15:04:05.120Z","organizationId":"019f3c1e-7a42-7d10-8b6e-2c5d9f0a41e7","key":"01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2","traceparent":"00-5f3a9c0e7b214d8e9a6c3f1e0b7d2a48-3c9e1f7a0b2d4e65-01","data":{"paymentId":"01a20e15-e0c2-7b19-8e3d-5a0c7f21d964","walletId":"01a0b52d-4c19-7e83-9a27-61f4d08c3b95","accountId":"01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2","status":"completed","reason":null,"amount":15000000,"currency":"COP","railTransactionId":"TX20261124150404546731","entryId":"01a20e15-e2fe-7c55-9b0a-d73e4f6182ac","netAmount":14328750,"chargesAmount":671250,"availableAt":"2026-11-25T15:04:05.118Z","releaseHoldId":"01a20e15-e2fe-7d8a-a4c1-29b05e7f3d60","returnId":null}}
```

- **Cuerpo**: el sobre del evento en JSON, exactamente el mensaje del catálogo, con su `schemaVersion`; aquí, el
  `payment.completed` del [ejemplo](README.md#pagos) del catálogo.
- **`Content-Type`**: `application/json`.
- **`Ledger-Event-Id`**: el `id` del evento.
- **`Ledger-Event-Type`**: el `type` del evento.
- **`Ledger-Timestamp`**: el instante de este intento, en segundos Unix. Cada intento se firma otra vez con su propia
  marca de tiempo; el momento en que se escribió el evento es `occurredAt`, en el cuerpo.
- **`Ledger-Signature`**: `v1=` seguido del HMAC-SHA256, en hexadecimal en minúsculas, de
  `<event id>.<timestamp>.<raw body>`, con los bytes UTF-8 del secreto como clave.

No se envía ningún encabezado de contexto de traza: el receptor no se une a las trazas del libro mayor. El campo
`traceparent` del sobre se queda en el cuerpo, como en todo evento.

## Cómo verificar una entrega

1. **Lee el cuerpo sin procesar.** Toma sus bytes antes de cualquier análisis. La firma cubre exactamente esos bytes; un
   cuerpo analizado y escrito otra vez puede no pasar la verificación.
2. **Verifica la marca de tiempo.** Rechaza la solicitud si `Ledger-Timestamp` está a más de 5 minutos de tu reloj, por
   detrás o por delante: eso impide que alguien repita más tarde una solicitud interceptada.
3. **Vuelve a calcular la firma.** Calcula el HMAC-SHA256 de `Ledger-Event-Id`, un punto, `Ledger-Timestamp`, un punto y
   el cuerpo sin procesar, con los bytes UTF-8 del secreto como clave. Usa los dos encabezados exactamente como llegaron.
4. **Compara en tiempo constante.** Decodifica el hexadecimal que sigue a `v1=` y compáralo con tu resultado mediante una
   comparación hecha para secretos. Nunca compares con `==` o `equals` sobre cadenas: el tiempo que tardan le dice a un
   atacante qué parte de lo que adivinó era correcta.
5. **Analiza.** Solo ahora lee el cuerpo como JSON.
6. **Descarta los duplicados.** Si `Ledger-Event-Id` ya se procesó, responde otra vez 2xx y no hagas nada más.

Responde dentro de los 5 segundos: guarda el evento, responde 2xx y haz después cualquier trabajo lento. Responde 401 a
una solicitud que no pase la verificación; como cualquier respuesta distinta de 2xx, cuenta como un intento fallido.

### En Java

Solo con el JDK (Java 17 o posterior, por `HexFormat`):

```java
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Checks that a webhook delivery is recent and signed with the destination's secret, before its body is parsed. */
public final class WebhookSignatureVerifier {

    private static final long TOLERANCE_SECONDS = 5 * 60;

    private final SecretKeySpec key;

    public WebhookSignatureVerifier(String secret) {
        this.key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    /**
     * @param eventId   the Ledger-Event-Id header, as received
     * @param timestamp the Ledger-Timestamp header, as received
     * @param signature the Ledger-Signature header, as received
     * @param rawBody   the body's bytes, exactly as they arrived
     */
    public boolean verify(String eventId, String timestamp, String signature, byte[] rawBody) {
        if (eventId == null || timestamp == null || signature == null || rawBody == null
                || !signature.startsWith("v1=")) {
            return false;
        }
        long sentAt;
        try {
            sentAt = Long.parseLong(timestamp);
        } catch (NumberFormatException notSeconds) {
            return false;
        }
        long now = Instant.now().getEpochSecond();
        if (sentAt < now - TOLERANCE_SECONDS || sentAt > now + TOLERANCE_SECONDS) {
            return false; // too old or too far ahead: a replay, or a clock far off
        }
        byte[] received;
        try {
            received = HexFormat.of().parseHex(signature.substring("v1=".length()));
        } catch (IllegalArgumentException notHex) {
            return false;
        }
        byte[] expected;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            mac.update((eventId + "." + timestamp + ".").getBytes(StandardCharsets.UTF_8));
            expected = mac.doFinal(rawBody);
        } catch (GeneralSecurityException unavailable) {
            throw new IllegalStateException("HmacSHA256 is not available", unavailable);
        }
        return MessageDigest.isEqual(expected, received); // its time does not depend on the contents
    }
}
```

Llámalo con los tres encabezados y los bytes del cuerpo antes de pasarle el cuerpo a un analizador de JSON; cuando
responda false, responde 401 y detente ahí.

### A mano, en un shell

Para verificar una entrega a mano en tu propia máquina, guarda su cuerpo byte por byte, sin agregarle un salto de línea,
como `body.json`:

```sh
secret='<the destination secret>'
event_id='01a20e15-e300-7e07-b6d4-0f8a3c92e15b'   # Ledger-Event-Id
timestamp='1795532646'                            # Ledger-Timestamp
signature='v1=...'                                # Ledger-Signature, whole

now=$(date +%s)
if [ $((now - timestamp)) -gt 300 ] || [ $((timestamp - now)) -gt 300 ]; then
  echo 'more than 5 minutes away: refuse it'
fi

expected="v1=$( { printf '%s.%s.' "$event_id" "$timestamp"; cat body.json; } \
  | openssl dgst -sha256 -hmac "$secret" | sed 's/^.*= //' )"

if [ "$expected" = "$signature" ]; then echo 'the signature matches'; else echo 'the signature does not match'; fi
```

La comparación de cadenas del shell no se hace en tiempo constante: sirve para verificar a mano, nunca para un receptor.

En la pila local, el receptor de prueba del simulador verifica así la marca de tiempo y la firma de cada entrega
(comparando en tiempo constante), guarda lo que recibió y responde 401 cuando la comprobación falla.

## El secreto en reposo

El libro mayor guarda cifrado el secreto de cada destino, así que una copia de su base de datos o de una copia de
seguridad no firma
ninguna entrega sin la clave del libro mayor ([los secretos en reposo](../security/controls.md#los-secretos-en-reposo)). Del
lado del receptor, guarda el secreto en un lugar con el mismo cuidado.
