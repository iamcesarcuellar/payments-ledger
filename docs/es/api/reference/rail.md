# Riel

[English](../../../api/reference/rail.md) <!-- source: sha256 58384f84642d3b90 -->

Las llamadas que hace el riel simulado de pagos inmediatos, cada mensaje firmado por un participante.

| Operación | Resumen |
| --- | --- |
| [`POST /rail/v1/status-reports`](#post-railv1status-reports) | Aplica el aviso de liquidación del riel simulado sobre una transferencia entregada |
| [`POST /rail/v1/transfers`](#post-railv1transfers) | Recibe y decide una transferencia que entrega el riel simulado |

## `POST /rail/v1/status-reports`

**Aplica el aviso de liquidación del riel simulado sobre una transferencia entregada**

Recibe un pacs.002.001.10 en application/xml sobre una transacción que aceptó el libro mayor (OrgnlTxId): TxSts ACSC cuando el riel la liquidó, o RJCT con su motivo en StsRsnInf/Rsn/Cd cuando no la liquidó. ACSC registra un asiento que debita la cuenta de compensación del riel (1100) y acredita la billetera, toma de ella los cargos del comercio hacia la 4100, la 2400 y la 2500, y deja el pago completado, con su neto reservado mientras un plazo de liberación lo mantenga; en cambio, el dinero de una billetera cerrada va a la 2600, y el pago queda sin aplicar. RJCT deja el pago fallido con el motivo del riel, o con MS03 para un código que el libro mayor no conoce. Un aviso que coincide con cómo ya terminó el pago no cambia nada. Responde 204 sin cuerpo una vez aplicado, y un rechazo con application/problem+json.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| ninguno; el riel simulado, con firma | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Rail-Participant` | encabezado | string, obligatorio | El participante del libro mayor al que va dirigido el mensaje: seis dígitos. |
| `Rail-Timestamp` | encabezado | string, obligatorio | Cuándo se firmó el mensaje, en segundos Unix; se rechaza fuera de una ventana de 30 segundos. |
| `Rail-Signature` | encabezado | string, obligatorio | v1= y el Base64 seguro para URL de HMAC-SHA256, con el secreto compartido del participante, sobre rail-v1, el participante, la marca de tiempo, el método, la ruta y el SHA-256 hexadecimal del cuerpo, uno por línea. Las respuestas llevan los mismos encabezados, firmados sobre rail-v1-response, el participante, su marca de tiempo, el estado HTTP, la firma de la solicitud y el SHA-256 de su cuerpo. |

**Cuerpo de la solicitud** (`application/xml`, obligatorio)

Sin cuerpo.

**Respuesta** (`204`)

Sin cuerpo.

**Errores**

Propios: [`rail-signature-invalid`](../problems.md#rail-signature-invalid) (401), [`rail-message-rejected`](../problems.md#rail-message-rejected) (409), [`account-closed`](../problems.md#account-closed) (422), [`rail-message-invalid`](../problems.md#rail-message-invalid) (400); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, Cuerpo.

**No se graba una llamada que funcione**: Solo la llama el riel de pagos inmediatos simulado, con un mensaje ISO 20022 firmado por uno de sus participantes; el ejemplo es un mensaje sin firmar, que se rechaza.

**Ejemplo: `rail-signature-invalid`**

```sh
curl -s -X POST -H 'Content-Type: application/xml' "http://127.0.0.1:8700/rail/v1/status-reports" \
  --data-binary @- <<'XML'
<?xml version="1.0" encoding="UTF-8"?><Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08"/>
XML
```

```http
HTTP/1.1 401
Content-Type: application/problem+json

{
  "detail": "The message carries no valid signature of a participant of this ledger, or it is older than the signature window allows.",
  "status": 401,
  "title": "Signature not valid",
  "type": "https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/api/problems.md#rail-signature-invalid"
}
```

## `POST /rail/v1/transfers`

**Recibe y decide una transferencia que entrega el riel simulado**

Recibe un pacs.008.001.08 de una transacción en application/xml, con sus identificadores de mensaje y de transacción y su monto, cuyo agente del acreedor es el participante al que va dirigido el mensaje. El libro mayor la decide de inmediato y no mueve dinero: la rechaza con AM03 cuando la moneda no es COP, con AM02 cuando el monto no se puede leer, no es positivo o supera el límite de un pago inmediato, con AC03 cuando la llave no es una llave activa de las billeteras de la organización o la cuenta del acreedor no es la de esa billetera, con AC04 cuando la billetera está cerrada, y si no, la acepta. La misma transacción otra vez recibe la misma decisión, y su identificador con otro contenido recibe AM05; ninguna de las dos cambia nada. Responde con un pacs.002.001.10 en application/xml, TxSts ACCP o RJCT con el motivo en StsRsnInf/Rsn/Cd, y un rechazo con application/problem+json. El dinero se acredita solo cuando el riel informa que la transferencia se liquidó: en su aviso de liquidación (POST /rail/v1/status-reports) o en su respuesta cuando el libro mayor le pregunta por ella.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| ninguno; el riel simulado, con firma | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Rail-Participant` | encabezado | string, obligatorio | El participante del libro mayor al que va dirigido el mensaje: seis dígitos. |
| `Rail-Timestamp` | encabezado | string, obligatorio | Cuándo se firmó el mensaje, en segundos Unix; se rechaza fuera de una ventana de 30 segundos. |
| `Rail-Signature` | encabezado | string, obligatorio | v1= y el Base64 seguro para URL de HMAC-SHA256, con el secreto compartido del participante, sobre rail-v1, el participante, la marca de tiempo, el método, la ruta y el SHA-256 hexadecimal del cuerpo, uno por línea. Las respuestas llevan los mismos encabezados, firmados sobre rail-v1-response, el participante, su marca de tiempo, el estado HTTP, la firma de la solicitud y el SHA-256 de su cuerpo. |

**Cuerpo de la solicitud** (`application/xml`, obligatorio)

Sin cuerpo.

**Respuesta** (`200`, `application/xml`)

Sin cuerpo.

**Errores**

Propios: [`rail-signature-invalid`](../problems.md#rail-signature-invalid) (401), [`rail-message-invalid`](../problems.md#rail-message-invalid) (400); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, Cuerpo.

**No se graba una llamada que funcione**: Solo la llama el riel de pagos inmediatos simulado, con un mensaje ISO 20022 firmado por uno de sus participantes; el ejemplo es un mensaje sin firmar, que se rechaza.

**Ejemplo: `rail-signature-invalid`**

```sh
curl -s -X POST -H 'Content-Type: application/xml' "http://127.0.0.1:8700/rail/v1/transfers" \
  --data-binary @- <<'XML'
<?xml version="1.0" encoding="UTF-8"?><Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08"/>
XML
```

```http
HTTP/1.1 401
Content-Type: application/problem+json

{
  "detail": "The message carries no valid signature of a participant of this ledger, or it is older than the signature window allows.",
  "status": 401,
  "title": "Signature not valid",
  "type": "https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/api/problems.md#rail-signature-invalid"
}
```
