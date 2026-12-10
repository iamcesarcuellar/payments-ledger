# Llaves de pago

[English](../../../api/reference/payment-keys.md) <!-- source: sha256 6696f53d08657295 -->

Las llaves de una billetera en el riel simulado de pagos inmediatos, y sus códigos QR.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/wallets/{walletId}/payment-keys`](#get-apiv1walletswalletidpayment-keys) | Lista las llaves de una billetera |
| [`POST /api/v1/wallets/{walletId}/payment-keys`](#post-apiv1walletswalletidpayment-keys) | Registra una llave para una billetera |
| [`POST /api/v1/wallets/{walletId}/payment-keys/{keyId}/cancel`](#post-apiv1walletswalletidpayment-keyskeyidcancel) | Cancela una llave de una billetera |
| [`GET /api/v1/wallets/{walletId}/payment-keys/{keyId}/qr-code`](#get-apiv1walletswalletidpayment-keyskeyidqr-code) | Genera el contenido de un código QR para una llave activa |

## `GET /api/v1/wallets/{walletId}/payment-keys`

**Lista las llaves de una billetera**

Lee cada llave que ha tenido la billetera en el riel simulado de pagos inmediatos, sea cual sea su estado.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `keys.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `walletId` | ruta | string (uuid), obligatorio | El identificador de la billetera. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Las llaves de la billetera, primero la más reciente, sea cual sea su estado. |
| `items[].activatedAt` | string (date-time) | Cuándo el riel simulado registró la llave; null para una llave pendiente o rechazada. |
| `items[].cancelledAt` | string (date-time) | Cuándo se canceló la llave; null salvo que esté cancelada. |
| `items[].createdAt` | string (date-time) | Cuándo se creó la llave. |
| `items[].createdBy` | string (uuid) | Quién registró la llave: el identificador de un miembro o de un token de API. |
| `items[].createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `items[].id` | string (uuid) | El identificador de la llave. |
| `items[].refusal` | string | Por qué el riel simulado no tomó la llave; null salvo que esté rechazada. `taken`: el directorio del riel se la da a otra cuenta; `no_answer`: el riel no respondió, y la llave se sacó de su directorio. |
| `items[].status` | string | En qué estado está la llave. `pending`: el riel simulado la está registrando; `active`: la tienen tanto el libro mayor como el riel, y solo una llave activa recibe pagos; `cancelling`: el riel la está sacando de su directorio, y ningún pago le llega; `cancelled`: ya no la tiene ninguno de los dos; `refused`: el riel no la tomó, y `refusal` dice por qué. |
| `items[].type` | string | El tipo de llave. `document`: el número del documento de identidad del titular; `mobile`: un número de celular, 10 dígitos que empiezan por 3; `email`: un correo electrónico, en minúsculas; `alphanumeric`: @, hasta diez letras o dígitos del nombre del titular, y cuatro aleatorios; `merchant_code`: 10 dígitos aleatorios, solo para la billetera de un comercio. |
| `items[].value` | string | El valor de la llave; el valor de una llave `document` va enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `items[].walletId` | string (uuid) | El identificador de la billetera a la que pertenece la llave. |

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000052/payment-keys"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000053",
      "walletId": "019ae000-0000-7000-8000-000000000052",
      "type": "merchant_code",
      "value": "9000000001",
      "status": "active",
      "createdAt": "2026-12-02T15:05:00Z",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person",
      "activatedAt": "2026-12-02T15:05:00Z",
      "cancelledAt": null,
      "refusal": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000054",
      "walletId": "019ae000-0000-7000-8000-000000000052",
      "type": "mobile",
      "value": "3995550201",
      "status": "active",
      "createdAt": "2026-12-02T15:05:00Z",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person",
      "activatedAt": "2026-12-02T15:05:00Z",
      "cancelledAt": null,
      "refusal": null
    }
  ]
}
```

## `POST /api/v1/wallets/{walletId}/payment-keys`

**Registra una llave para una billetera**

Registra una llave que nombra la billetera en el riel simulado de pagos inmediatos: en el libro mayor y en el directorio del riel, o en ninguno de los dos. Solo una billetera activa en COP admite llaves, y con su primera llave la organización también queda inscrita como participante del riel. El libro mayor escribe el valor de las llaves `document` (el documento del titular), `alphanumeric` y `merchant_code`; las llaves `mobile` y `email` toman el valor que se da. Cuando el riel le da la llave a otra cuenta, la llave termina rechazada; cuando el riel no responde, la llave sigue pendiente, y más tarde el libro mayor la saca del directorio del riel y la rechaza, salvo que antes un reintento de la misma solicitud la registre. Responde 201 con la llave activa.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `keys.manage`; una sesión o un token de API | obligatorio | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `walletId` | ruta | string (uuid), obligatorio | El identificador de la billetera. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string, obligatorio | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. Obligatoria: una solicitud sin ella se responde con 400 idempotency-key-required. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `type` | string, obligatorio | El tipo de llave que se registra; el libro mayor mismo escribe el valor de las llaves `document`, `alphanumeric` y `merchant_code`. `document`: el número del documento de identidad del titular; `mobile`: un número de celular, 10 dígitos que empiezan por 3; `email`: un correo electrónico, en minúsculas; `alphanumeric`: @, hasta diez letras o dígitos del nombre del titular, y cuatro aleatorios; `merchant_code`: 10 dígitos aleatorios, solo para la billetera de un comercio. |
| `value` | string | El valor de la llave, de 254 caracteres como mucho: se da para las llaves `mobile` y `email`, y se omite para las demás, cuyo valor escribe el libro mayor. Un número de celular son 10 dígitos que empiezan por 3, una vez quitados los espacios, los paréntesis, los guiones y un +57 al principio; un correo electrónico tiene como mucho 64 caracteres, con una @ y un punto después de ella, y se guarda en minúsculas. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `activatedAt` | string (date-time) | Cuándo el riel simulado registró la llave; null para una llave pendiente o rechazada. |
| `cancelledAt` | string (date-time) | Cuándo se canceló la llave; null salvo que esté cancelada. |
| `createdAt` | string (date-time) | Cuándo se creó la llave. |
| `createdBy` | string (uuid) | Quién registró la llave: el identificador de un miembro o de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `id` | string (uuid) | El identificador de la llave. |
| `refusal` | string | Por qué el riel simulado no tomó la llave; null salvo que esté rechazada. `taken`: el directorio del riel se la da a otra cuenta; `no_answer`: el riel no respondió, y la llave se sacó de su directorio. |
| `status` | string | En qué estado está la llave. `pending`: el riel simulado la está registrando; `active`: la tienen tanto el libro mayor como el riel, y solo una llave activa recibe pagos; `cancelling`: el riel la está sacando de su directorio, y ningún pago le llega; `cancelled`: ya no la tiene ninguno de los dos; `refused`: el riel no la tomó, y `refusal` dice por qué. |
| `type` | string | El tipo de llave. `document`: el número del documento de identidad del titular; `mobile`: un número de celular, 10 dígitos que empiezan por 3; `email`: un correo electrónico, en minúsculas; `alphanumeric`: @, hasta diez letras o dígitos del nombre del titular, y cuatro aleatorios; `merchant_code`: 10 dígitos aleatorios, solo para la billetera de un comercio. |
| `value` | string | El valor de la llave; el valor de una llave `document` va enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `walletId` | string (uuid) | El identificador de la billetera a la que pertenece la llave. |

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`key-registration-in-progress`](../problems.md#key-registration-in-progress) (409), [`key-already-registered`](../problems.md#key-already-registered) (409), [`key-not-active`](../problems.md#key-not-active) (409), [`wallet-takes-no-keys`](../problems.md#wallet-takes-no-keys) (422), [`key-type-not-allowed`](../problems.md#key-type-not-allowed) (422), [`key-value-invalid`](../problems.md#key-value-invalid) (422), [`rail-unavailable`](../problems.md#rail-unavailable) (503); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave obligatoria.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-key-0001' -H 'Content-Type: application/json' "$API/wallets/019ae000-0000-7000-8000-000000000052/payment-keys" \
  -d '{"type":"mobile","value":"3995550299"}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000055",
  "walletId": "019ae000-0000-7000-8000-000000000052",
  "type": "mobile",
  "value": "3995550299",
  "status": "active",
  "createdAt": "2026-12-02T15:14:05Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "activatedAt": "2026-12-02T15:14:05Z",
  "cancelledAt": null,
  "refusal": null
}
```

## `POST /api/v1/wallets/{walletId}/payment-keys/{keyId}/cancel`

**Cancela una llave de una billetera**

Saca de uso una llave activa: desde el momento en que está en cancelación, ningún pago le llega, y queda cancelada una vez que el riel simulado de pagos inmediatos la ha sacado de su directorio. Una llave cancelada se responde tal como está; por una llave que sigue en cancelación, se le pregunta otra vez al riel. Cuando el riel no responde, la llave sigue en cancelación hasta que el libro mayor termina la cancelación con el riel.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `keys.manage`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `walletId` | ruta | string (uuid), obligatorio | El identificador de la billetera. |
| `keyId` | ruta | string (uuid), obligatorio | El identificador de la llave. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `activatedAt` | string (date-time) | Cuándo el riel simulado registró la llave; null para una llave pendiente o rechazada. |
| `cancelledAt` | string (date-time) | Cuándo se canceló la llave; null salvo que esté cancelada. |
| `createdAt` | string (date-time) | Cuándo se creó la llave. |
| `createdBy` | string (uuid) | Quién registró la llave: el identificador de un miembro o de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `id` | string (uuid) | El identificador de la llave. |
| `refusal` | string | Por qué el riel simulado no tomó la llave; null salvo que esté rechazada. `taken`: el directorio del riel se la da a otra cuenta; `no_answer`: el riel no respondió, y la llave se sacó de su directorio. |
| `status` | string | En qué estado está la llave. `pending`: el riel simulado la está registrando; `active`: la tienen tanto el libro mayor como el riel, y solo una llave activa recibe pagos; `cancelling`: el riel la está sacando de su directorio, y ningún pago le llega; `cancelled`: ya no la tiene ninguno de los dos; `refused`: el riel no la tomó, y `refusal` dice por qué. |
| `type` | string | El tipo de llave. `document`: el número del documento de identidad del titular; `mobile`: un número de celular, 10 dígitos que empiezan por 3; `email`: un correo electrónico, en minúsculas; `alphanumeric`: @, hasta diez letras o dígitos del nombre del titular, y cuatro aleatorios; `merchant_code`: 10 dígitos aleatorios, solo para la billetera de un comercio. |
| `value` | string | El valor de la llave; el valor de una llave `document` va enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `walletId` | string (uuid) | El identificador de la billetera a la que pertenece la llave. |

**Errores**

Propios: [`key-not-found`](../problems.md#key-not-found) (404), [`key-not-active`](../problems.md#key-not-active) (409), [`rail-unavailable`](../problems.md#rail-unavailable) (503); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000052/payment-keys/019ae000-0000-7000-8000-000000000055/cancel"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000055",
  "walletId": "019ae000-0000-7000-8000-000000000052",
  "type": "mobile",
  "value": "3995550299",
  "status": "cancelled",
  "createdAt": "2026-12-02T15:14:05Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "activatedAt": "2026-12-02T15:14:05Z",
  "cancelledAt": "2026-12-02T15:14:15Z",
  "refusal": null
}
```

## `GET /api/v1/wallets/{walletId}/payment-keys/{keyId}/qr-code`

**Genera el contenido de un código QR para una llave activa**

Responde JSON (application/json), no una imagen: `content` es el texto que se codifica en una imagen QR, hecho de objetos de datos que llevan la llave, el nombre del titular, una ciudad y una categoría de comercio, y cerrado por una suma de comprobación CRC-16. Sin `amount`, el código es estático y el pagador escribe el monto; con uno, es dinámico y también lleva el monto y una referencia, que llega al libro mayor con el pago. La llave viaja bajo un identificador propio del simulador, así que solo el riel simulado de pagos inmediatos lee el código. No se registra nada.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `keys.manage`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `walletId` | ruta | string (uuid), obligatorio | El identificador de la billetera. |
| `keyId` | ruta | string (uuid), obligatorio | El identificador de la llave. |
| `amount` | consulta | integer (int64) | El monto que paga el pagador, en la unidad menor de su moneda: de 1 al máximo que admite un pago inmediato, 1.211.000.000 (COP 12.110.000) de forma predeterminada. Si se omite, el código es estático y el pagador escribe el monto. |
| `reference` | consulta | string | La referencia que lleva un código dinámico: de 1 a 25 letras, dígitos o guiones, solo con `amount`. Si se omite, el libro mayor genera `QR-` y 8 caracteres. |
| `merchantCategory` | consulta | string | La categoría de comercio que lleva el código: cuatro dígitos; `0000` si se omite. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `amount` | integer (int64) | El monto que paga el pagador, en la unidad menor de su moneda; null para un código estático. |
| `content` | string | El texto que codifica una imagen QR, solo para el riel simulado: objetos de datos de un identificador de dos dígitos, una longitud de dos dígitos y un valor, cerrados por una suma de comprobación CRC-16 (63). Llevan el formato (00, y 01: 11 estático o 12 dinámico), la llave bajo el identificador propio del simulador (26), la categoría (52), la moneda (53: 170), el monto en pesos con dos decimales (54, solo dinámico), el país (58: CO), el nombre (59), la ciudad (60) y la referencia (62, solo dinámico). |
| `currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `keyId` | string (uuid) | El identificador de la llave. |
| `keyType` | string | El tipo de llave. `document`: el número del documento de identidad del titular; `mobile`: un número de celular, 10 dígitos que empiezan por 3; `email`: un correo electrónico, en minúsculas; `alphanumeric`: @, hasta diez letras o dígitos del nombre del titular, y cuatro aleatorios; `merchant_code`: 10 dígitos aleatorios, solo para la billetera de un comercio. |
| `keyValue` | string | El valor de la llave, completo, tal como lo lleva el código: aquí el valor de una llave `document` no va enmascarado. |
| `kind` | string | Si el código lleva un monto. `dynamic`: la llave, un monto y una referencia; `static`: solo la llave, y el pagador escribe el monto. |
| `merchantCategory` | string | La categoría de comercio que lleva el código: cuatro dígitos, `0000` cuando no se pidió ninguna. |
| `merchantCity` | string | La ciudad que lleva el código, en ASCII imprimible y con 15 caracteres como mucho: Medellin, salvo que el libro mayor esté configurado de otra forma. |
| `merchantName` | string | El nombre que lleva el código: el nombre del titular de la billetera en ASCII imprimible sin tildes, recortado a 25 caracteres, o `NA` cuando no queda nada. |
| `reference` | string | La referencia que el código lleva al libro mayor con el pago: la que se pidió, o `QR-` y 8 caracteres generados; null para un código estático. |

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`key-not-found`](../problems.md#key-not-found) (404), [`key-not-active`](../problems.md#key-not-active) (409), [`payment-amount-out-of-range`](../problems.md#payment-amount-out-of-range) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000052/payment-keys/019ae000-0000-7000-8000-000000000055/qr-code?amount=8500000&reference=PEDIDO-0042"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "kind": "dynamic",
  "content": "00020101021226360018SIM.PAYMENTSLEDGER02103995550299520400005303170540885000.005802CO5923Flores Demo Santa Elena6008Medellin62150511PEDIDO-00426304F2AD",
  "keyId": "019ae000-0000-7000-8000-000000000055",
  "keyType": "mobile",
  "keyValue": "3995550299",
  "amount": 8500000,
  "currency": "COP",
  "reference": "PEDIDO-0042",
  "merchantName": "Flores Demo Santa Elena",
  "merchantCity": "Medellin",
  "merchantCategory": "0000"
}
```
