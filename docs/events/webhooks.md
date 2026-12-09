# Webhooks

A webhook sends the events of an organization's payments, returns, refunds, payouts and reconciliation to an address of
its choice over HTTP, each request signed with a secret that only the ledger and the receiver know. The body of every
request is the event exactly as [the catalogue](README.md) describes it.

## Destinations

An organization sends its events to webhook destinations (`/api/v1/webhooks` in the API; Webhooks in the panel). Each
one has:

- a **URL**, `http` or `https`;
- a **description**;
- the **types** it subscribes to, among those of payments, their returns, refunds, payouts and reconciliation: every
  type of `ledger.payments.v1`, `ledger.payouts.v1` and `ledger.reconciliation.v1` in the
  [catalogue](README.md#catalogue). Movements and holds are not offered;
- a **status**: `active`, `paused` or `disabled`;
- a **secret**, shown once: when the destination is created, and each time the secret is rotated.

Rotating replaces the secret at once: every delivery signed after the rotation uses the new secret, and the old one no
longer verifies. Give the receiver the new secret right away; an attempt it refuses meanwhile counts as failed and is
tried again on the usual schedule.

### Where a destination may point

A destination is a receiver on the internet. Its host must resolve, and only to public addresses: an address that is
private, loopback, link-local, shared, reserved, multicast or for documentation, a cloud's metadata address among them,
or a name that resolves to one, is refused when the destination is created
([webhook-url-not-allowed](../api/problems.md#webhook-url-not-allowed)). Each attempt checks the host again, on the
addresses its name resolves to at that moment, and connects only to those: a name that turns to an address inside the
network after the destination was created is not reached. Redirects are not followed: a `3xx` answer is a failed
attempt, like any answer outside `2xx`.

A local stack names the receivers inside it that it calls, in `ledger.webhooks.internal-receivers`: the simulator's test
receiver, and the runner of the stack's tests. Only a local stack or the tests may name one (`ledger.environment` set to
`local` or `test`); a service given that setting anywhere else refuses to start.

## Deliveries

- **One per event and destination.** The worker's `webhooks` consumer creates a delivery for every active destination
  subscribed to the event's type, once, however many times the event reaches it.
- **Sending.** A job sends each delivery outside any database transaction: the whole attempt, connecting and answering
  included, lasts at most 5 seconds, and it reads no more than 64 KiB of the answer's body, which it throws away. A 2xx
  answer delivers it; any other answer, or none in time, is a failed attempt.
- **What an attempt shows.** An attempt that was answered shows the status and how long it took: `delivered` or
  `http_error`. One that was not, whether the connection was refused, the time ran out or the address turned out to be
  inside the network, shows `unreachable`, with no status, no duration and no reason: a destination that fails tells
  nothing about what listens where. The worker's log keeps the reason, for whoever runs the service.
- **Retries.** A failed attempt is tried again after 5 seconds, then after 10, 20 and 40 seconds: five attempts in all.
  When they run out, the delivery is failed.
- **Disabling.** After 3 failed deliveries in a row, the system disables the destination and says why: its
  `disabledReason` is `consecutive_failures`.
- **Paused.** A paused destination gets no new deliveries; those already waiting stay until it is resumed. Events that
  the worker's `webhooks` consumer applies while it is paused are never delivered to it, not even once it is resumed.
- **Disabled.** A disabled destination gets no new deliveries, and those waiting end failed. An attempt that was out
  when it was disabled is kept in its delivery's record: the delivery is delivered if that attempt delivered it, and
  stays failed otherwise.
- **Resending.** A delivery of an active destination can be sent again by hand, whatever it became: one attempt, at
  once, and the delivery ends as that attempt says (a delivered delivery resent without success is failed). A resend
  asked for while an attempt is out is still made, even when that attempt was the last of the schedule.

The schedule comes from `ledger.webhooks.max-attempts` (5, the first attempt included), `ledger.webhooks.first-retry`
(5 seconds), `ledger.webhooks.backoff-multiplier` (2: each wait doubles the one before) and
`ledger.webhooks.max-retry-wait` (the longest any wait may grow); the time limit from `ledger.webhooks.timeout`
(5 seconds); the most of an answer's body that is read from `ledger.webhooks.max-response-bytes` (65536); and the
disabling from `ledger.webhooks.disable-after` (3).

Webhooks are delivered at least once, signed, and in no particular order. The same event can arrive more than once: an
answer that is lost or comes too late makes the attempt fail, and the delivery is sent again; a delivery can also be
resent by hand. Events can arrive out of order too: a retry or a resend comes after events that happened later. A
receiver must therefore be idempotent by the event's identifier, `Ledger-Event-Id` (the envelope's `id`). Each body
carries the whole state of its payment, return, refund or payout after the change, and statuses only move forward (each
family's lifecycle is in [the catalogue](README.md#bodies)), so a receiver can keep the furthest status it has seen of
each operation and ignore one that arrives behind it.

## The request

Each attempt is one `POST` to the destination's URL:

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

- **Body**: the event's envelope as JSON, exactly the message of the catalogue, with its `schemaVersion`; here, the
  `payment.completed` of the catalogue's [example](README.md#payments).
- **`Content-Type`**: `application/json`.
- **`Ledger-Event-Id`**: the event's `id`.
- **`Ledger-Event-Type`**: the event's `type`.
- **`Ledger-Timestamp`**: the instant of this attempt, in Unix seconds. Each attempt is signed again with its own
  timestamp; when the event itself was written is `occurredAt`, in the body.
- **`Ledger-Signature`**: `v1=` followed by the lowercase hexadecimal HMAC-SHA256 of
  `<event id>.<timestamp>.<raw body>`, keyed with the secret's UTF-8 bytes.

No trace context header is sent: the receiver does not join the ledger's traces. The envelope's `traceparent` field
stays in the body, as in every event.

## Verifying a delivery

1. **Read the raw body.** Take its bytes before any parsing. The signature covers those exact bytes; a body parsed and
   written again may not verify.
2. **Check the timestamp.** Refuse the request if `Ledger-Timestamp` is more than 5 minutes away from your clock,
   behind or ahead: that keeps a captured request from being replayed later.
3. **Recompute the signature.** Compute the HMAC-SHA256 of `Ledger-Event-Id`, a dot, `Ledger-Timestamp`, a dot and the
   raw body, keyed with the secret's UTF-8 bytes. Use the two headers exactly as they arrived.
4. **Compare in constant time.** Decode the hexadecimal after `v1=` and compare it with your result through a comparison
   made for secrets. Never compare with `==` or `equals` on strings: the time they take tells an attacker how much of a
   guess was right.
5. **Parse.** Only now read the body as JSON.
6. **Deduplicate.** If `Ledger-Event-Id` was processed already, answer 2xx again and do nothing more.

Answer within the 5 seconds: store the event, answer 2xx, and do any slow work afterwards. Answer a request that fails
verification with 401; like any answer other than 2xx, it counts as a failed attempt.

### In Java

With the JDK alone (Java 17 or later, for `HexFormat`):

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

Call it with the three headers and the body's bytes before handing the body to a JSON parser; when it answers false,
answer 401 and stop there.

### By hand, in a shell

To check a delivery by hand on your own machine, save its body byte for byte, with no newline added, as `body.json`:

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

The shell's comparison of strings does not take constant time: it is fine for checking by hand, never for a receiver.

On the local stack, the simulator's test receiver checks the timestamp and the signature of every delivery this way
(comparing in constant time), keeps what it received, and answers 401 when the check fails.

## The secret at rest

The ledger keeps each destination's secret sealed with AES-256-GCM, under a key of its own configuration
([ADR 173](../adr/0173-secrets-the-product-reads-back-are-sealed-by-the-application.md)): a copy of its database, or of a
backup, signs no delivery without that key. The secret is shown only when it is made and when it is rotated; keep it on
the receiver's side in a place of the same care.
