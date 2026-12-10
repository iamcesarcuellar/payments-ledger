# Tarifas

[English](../../../api/reference/pricing.md) <!-- source: sha256 a7f4845ef20e1d35 -->

Comisiones, IVA, retenciones y el plazo de liberación, los de la organización y los de cada comercio.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/pricing`](#get-apiv1pricing) | Lee las tarifas de la organización con su historial |
| [`POST /api/v1/pricing/agent`](#post-apiv1pricingagent) | Define una versión nueva de los datos del agente de retención |
| [`POST /api/v1/pricing/fee`](#post-apiv1pricingfee) | Define una versión nueva de la comisión de la organización |
| [`POST /api/v1/pricing/release`](#post-apiv1pricingrelease) | Define una versión nueva del plazo de liberación de la organización |
| [`POST /api/v1/pricing/vat`](#post-apiv1pricingvat) | Define una versión nueva del porcentaje de IVA sobre la comisión |
| [`POST /api/v1/pricing/withholdings`](#post-apiv1pricingwithholdings) | Crea una regla de retención |
| [`POST /api/v1/pricing/withholdings/{ruleId}/versions`](#post-apiv1pricingwithholdingsruleidversions) | Define una versión nueva de una regla de retención |
| [`GET /api/v1/wallets/{walletId}/pricing`](#get-apiv1walletswalletidpricing) | Lee las excepciones de tarifas de un comercio y lo que se aplica ahora |
| [`POST /api/v1/wallets/{walletId}/pricing/fee`](#post-apiv1walletswalletidpricingfee) | Define una versión nueva de la excepción de comisión de un comercio |
| [`POST /api/v1/wallets/{walletId}/pricing/release`](#post-apiv1walletswalletidpricingrelease) | Define una versión nueva del plazo de liberación de un comercio |

## `GET /api/v1/pricing`

**Lee las tarifas de la organización con su historial**

Lee cada tarifa de la organización, cada una con la versión vigente y todas sus versiones: la comisión que pagan los comercios sobre los pagos entrantes del riel simulado de pagos inmediatos, el porcentaje de IVA sobre la comisión, las reglas de retención con sus límites, el plazo de liberación del dinero de los comercios y los datos de la organización como agente de retención. Las excepciones propias de un comercio se leen con `GET /api/v1/wallets/{walletId}/pricing`.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `pricing.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `agent` | object | Los datos de la organización como agente de retención, con su historial. |
| `agent.current` | object | La versión vigente: la más reciente; null cuando nunca hubo una. |
| `agent.current.address` | string | La dirección de la organización. |
| `agent.current.city` | string | La ciudad de la dirección. |
| `agent.current.createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `agent.current.createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `agent.current.effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión; un resumen de retenciones lleva la versión vigente cuando se genera. |
| `agent.current.id` | string (uuid) | El identificador de la versión. |
| `agent.current.legalName` | string | La razón social de la organización. |
| `agent.current.nit` | string | El NIT de la organización: los dígitos, un guion y el dígito de verificación. |
| `agent.versions` | object[] | Cada versión, primero la más reciente. |
| `agent.versions[].address` | string | La dirección de la organización. |
| `agent.versions[].city` | string | La ciudad de la dirección. |
| `agent.versions[].createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `agent.versions[].createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `agent.versions[].effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión; un resumen de retenciones lleva la versión vigente cuando se genera. |
| `agent.versions[].id` | string (uuid) | El identificador de la versión. |
| `agent.versions[].legalName` | string | La razón social de la organización. |
| `agent.versions[].nit` | string | El NIT de la organización: los dígitos, un guion y el dígito de verificación. |
| `fee` | object | La comisión de la organización sobre los pagos entrantes del riel, con su historial. |
| `fee.current` | object | La versión vigente: la más reciente; null cuando nunca hubo una. |
| `fee.current.createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `fee.current.createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `fee.current.currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `fee.current.effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `fee.current.enabled` | boolean | Si la versión define una comisión. False la termina: para la comisión de la organización, los comercios sin una excepción activa no pagan ninguna; para una excepción, la comisión de la organización, si está activa, se le aplica otra vez al comercio. |
| `fee.current.fixedAmount` | integer (int64) | La parte fija de la comisión, sumada a lo que da el porcentaje, en la unidad menor de su moneda; null cuando `enabled` es false. |
| `fee.current.id` | string (uuid) | El identificador de la versión. |
| `fee.current.maximumAmount` | integer (int64) | El monto al que se baja la comisión cuando el porcentaje y la parte fija dan más, en la unidad menor de su moneda; null cuando no hay ninguno. |
| `fee.current.minimumAmount` | integer (int64) | El monto al que se sube la comisión cuando el porcentaje y la parte fija dan menos, en la unidad menor de su moneda; null cuando no hay ninguno. |
| `fee.current.rail` | string | El riel al que corresponde la comisión. `instant`: el riel simulado de pagos inmediatos. |
| `fee.current.rate` | integer (int32) | El porcentaje de la comisión sobre el monto del pago, en milésimas de punto porcentual (1200 es 1,2 %); null cuando `enabled` es false. |
| `fee.current.walletId` | string (uuid) | El identificador de la billetera del comercio, para la excepción de un comercio; null para la comisión de la organización. |
| `fee.versions` | object[] | Cada versión, primero la más reciente. |
| `fee.versions[].createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `fee.versions[].createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `fee.versions[].currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `fee.versions[].effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `fee.versions[].enabled` | boolean | Si la versión define una comisión. False la termina: para la comisión de la organización, los comercios sin una excepción activa no pagan ninguna; para una excepción, la comisión de la organización, si está activa, se le aplica otra vez al comercio. |
| `fee.versions[].fixedAmount` | integer (int64) | La parte fija de la comisión, sumada a lo que da el porcentaje, en la unidad menor de su moneda; null cuando `enabled` es false. |
| `fee.versions[].id` | string (uuid) | El identificador de la versión. |
| `fee.versions[].maximumAmount` | integer (int64) | El monto al que se baja la comisión cuando el porcentaje y la parte fija dan más, en la unidad menor de su moneda; null cuando no hay ninguno. |
| `fee.versions[].minimumAmount` | integer (int64) | El monto al que se sube la comisión cuando el porcentaje y la parte fija dan menos, en la unidad menor de su moneda; null cuando no hay ninguno. |
| `fee.versions[].rail` | string | El riel al que corresponde la comisión. `instant`: el riel simulado de pagos inmediatos. |
| `fee.versions[].rate` | integer (int32) | El porcentaje de la comisión sobre el monto del pago, en milésimas de punto porcentual (1200 es 1,2 %); null cuando `enabled` es false. |
| `fee.versions[].walletId` | string (uuid) | El identificador de la billetera del comercio, para la excepción de un comercio; null para la comisión de la organización. |
| `rail` | string | El riel de `fee`. `instant`: el riel simulado de pagos inmediatos. |
| `release` | object | El plazo de liberación de la organización para el dinero de los comercios, con su historial. |
| `release.current` | object | La versión vigente: la más reciente; null cuando nunca hubo una. |
| `release.current.createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `release.current.createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `release.current.delaySeconds` | integer (int32) | Cuánto tiempo queda apartado el dinero de un comercio que viene de un pago después de que el pago se acredita, en segundos: 0 para disponible de inmediato, o de 60 a 2.592.000 (de un minuto a 30 días). Null cuando `enabled` es false. |
| `release.current.effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `release.current.enabled` | boolean | Si la versión define un plazo. Siempre true para el de la organización; false termina la excepción de un comercio, y el plazo de la organización se aplica otra vez. |
| `release.current.id` | string (uuid) | El identificador de la versión. |
| `release.current.walletId` | string (uuid) | El identificador de la billetera del comercio, para la excepción de un comercio; null para el plazo de la organización. |
| `release.versions` | object[] | Cada versión, primero la más reciente. |
| `release.versions[].createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `release.versions[].createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `release.versions[].delaySeconds` | integer (int32) | Cuánto tiempo queda apartado el dinero de un comercio que viene de un pago después de que el pago se acredita, en segundos: 0 para disponible de inmediato, o de 60 a 2.592.000 (de un minuto a 30 días). Null cuando `enabled` es false. |
| `release.versions[].effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `release.versions[].enabled` | boolean | Si la versión define un plazo. Siempre true para el de la organización; false termina la excepción de un comercio, y el plazo de la organización se aplica otra vez. |
| `release.versions[].id` | string (uuid) | El identificador de la versión. |
| `release.versions[].walletId` | string (uuid) | El identificador de la billetera del comercio, para la excepción de un comercio; null para el plazo de la organización. |
| `vat` | object | El porcentaje de IVA sobre la comisión, con su historial. |
| `vat.current` | object | La versión vigente: la más reciente; null cuando nunca hubo una. |
| `vat.current.createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `vat.current.createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `vat.current.effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `vat.current.id` | string (uuid) | El identificador de la versión. |
| `vat.current.rate` | integer (int32) | El porcentaje de IVA sobre la comisión, en milésimas de punto porcentual (1200 es 1,2 %). |
| `vat.versions` | object[] | Cada versión, primero la más reciente. |
| `vat.versions[].createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `vat.versions[].createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `vat.versions[].effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `vat.versions[].id` | string (uuid) | El identificador de la versión. |
| `vat.versions[].rate` | integer (int32) | El porcentaje de IVA sobre la comisión, en milésimas de punto porcentual (1200 es 1,2 %). |
| `withholdings` | object | Las reglas de retención, con sus límites. |
| `withholdings.enabledCount` | integer (int32) | Cuántas reglas están activas, según sus versiones vigentes. |
| `withholdings.enabledRate` | integer (int32) | Lo que suman los porcentajes de las reglas activas, en milésimas de punto porcentual (1200 es 1,2 %). |
| `withholdings.maxEnabled` | integer (int32) | El máximo de reglas que pueden estar activas a la vez: 10. |
| `withholdings.maxTotalRate` | integer (int32) | Lo máximo que pueden sumar los porcentajes de las reglas activas, en milésimas de punto porcentual (1200 es 1,2 %): 100.000, que es 100 %. |
| `withholdings.rules` | object[] | Las reglas de retención, primero la más antigua: el orden en el que se toman las retenciones de un pago, cada una recortada a lo que queda cuando no caben en su monto. |
| `withholdings.rules[].createdAt` | string (date-time) | Cuándo se creó la regla. |
| `withholdings.rules[].createdBy` | string (uuid) | Quién creó la regla: el identificador de un miembro o el de un token de API. |
| `withholdings.rules[].createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `withholdings.rules[].current` | object | La versión vigente: la más reciente. |
| `withholdings.rules[].current.createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `withholdings.rules[].current.createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `withholdings.rules[].current.effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `withholdings.rules[].current.enabled` | boolean | Si la regla está activa en esta versión. |
| `withholdings.rules[].current.id` | string (uuid) | El identificador de la versión. |
| `withholdings.rules[].current.name` | string | El nombre de la regla en esta versión, que los resúmenes de retenciones llevan como concepto de una línea. |
| `withholdings.rules[].current.rate` | integer (int32) | El porcentaje de la regla sobre el monto de cada pago en esta versión, en milésimas de punto porcentual (1200 es 1,2 %). |
| `withholdings.rules[].current.ruleId` | string (uuid) | El identificador de la regla de la versión. |
| `withholdings.rules[].id` | string (uuid) | El identificador de la regla. |
| `withholdings.rules[].tax` | string | El impuesto a título del cual retiene la regla, la etiqueta que lleva en los resúmenes de retenciones; nunca cambia. `income`: renta; `vat`: IVA; `ica`: ICA. |
| `withholdings.rules[].versions` | object[] | Cada versión de la regla, primero la más reciente. |
| `withholdings.rules[].versions[].createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `withholdings.rules[].versions[].createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `withholdings.rules[].versions[].effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `withholdings.rules[].versions[].enabled` | boolean | Si la regla está activa en esta versión. |
| `withholdings.rules[].versions[].id` | string (uuid) | El identificador de la versión. |
| `withholdings.rules[].versions[].name` | string | El nombre de la regla en esta versión, que los resúmenes de retenciones llevan como concepto de una línea. |
| `withholdings.rules[].versions[].rate` | integer (int32) | El porcentaje de la regla sobre el monto de cada pago en esta versión, en milésimas de punto porcentual (1200 es 1,2 %). |
| `withholdings.rules[].versions[].ruleId` | string (uuid) | El identificador de la regla de la versión. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/pricing"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "rail": "instant",
  "fee": {
    "current": {
      "id": "019ae000-0000-7000-8000-000000000061",
      "rail": "instant",
      "walletId": null,
      "enabled": true,
      "rate": 1200,
      "fixedAmount": 30000,
      "minimumAmount": null,
      "maximumAmount": null,
      "currency": "COP",
      "effectiveFrom": "2026-12-02T15:05:00Z",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person"
    },
    "versions": [
      {
        "id": "019ae000-0000-7000-8000-000000000061",
        "rail": "instant",
        "walletId": null,
        "enabled": true,
        "rate": 1200,
        "fixedAmount": 30000,
        "minimumAmount": null,
        "maximumAmount": null,
        "currency": "COP",
        "effectiveFrom": "2026-12-02T15:05:00Z",
        "createdBy": "019ac7a0-0000-7000-8000-000000000101",
        "createdByKind": "person"
      }
    ]
  },
  "vat": {
    "current": {
      "id": "019ae000-0000-7000-8000-000000000058",
      "rate": 19000,
      "effectiveFrom": "2026-12-02T15:05:00Z",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person"
    },
    "versions": [
      {
        "id": "019ae000-0000-7000-8000-000000000058",
        "rate": 19000,
        "effectiveFrom": "2026-12-02T15:05:00Z",
        "createdBy": "019ac7a0-0000-7000-8000-000000000101",
        "createdByKind": "person"
      }
    ]
  },
  "withholdings": {
    "maxEnabled": 10,
    "maxTotalRate": 100000,
    "enabledCount": 1,
    "enabledRate": 1500,
    "rules": [
      {
        "id": "019ae000-0000-7000-8000-000000000060",
        "tax": "income",
        "createdAt": "2026-12-02T15:05:00Z",
        "createdBy": "019ac7a0-0000-7000-8000-000000000101",
        "createdByKind": "person",
        "current": {
          "id": "019ae000-0000-7000-8000-000000000059",
          "ruleId": "019ae000-0000-7000-8000-000000000060",
          "name": "Income tax withholding (example rate)",
          "rate": 1500,
          "enabled": true,
          "effectiveFrom": "2026-12-02T15:05:00Z",
          "createdBy": "019ac7a0-0000-7000-8000-000000000101",
          "createdByKind": "person"
        },
        "versions": [
          {
            "id": "019ae000-0000-7000-8000-000000000059",
            "ruleId": "019ae000-0000-7000-8000-000000000060",
            "name": "Income tax withholding (example rate)",
            "rate": 1500,
            "enabled": true,
            "effectiveFrom": "2026-12-02T15:05:00Z",
            "createdBy": "019ac7a0-0000-7000-8000-000000000101",
            "createdByKind": "person"
          }
        ]
      }
    ]
  },
  "release": {
    "current": {
      "id": "019ae000-0000-7000-8000-000000000092",
      "walletId": null,
      "enabled": true,
      "delaySeconds": 86400,
      "effectiveFrom": "2026-12-02T15:05:00Z",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person"
    },
    "versions": [
      {
        "id": "019ae000-0000-7000-8000-000000000092",
        "walletId": null,
        "enabled": true,
        "delaySeconds": 86400,
        "effectiveFrom": "2026-12-02T15:05:00Z",
        "createdBy": "019ac7a0-0000-7000-8000-000000000101",
        "createdByKind": "person"
      }
    ]
  },
  "agent": {
    "current": {
      "id": "019ae000-0000-7000-8000-000000000093",
      "legalName": "Demo Marketplace SAS",
      "nit": "999000111-4",
      "address": "Calle 10 # 00-00, oficina 101 (synthetic address)",
      "city": "Medellín",
      "effectiveFrom": "2026-12-02T15:05:00Z",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person"
    },
    "versions": [
      {
        "id": "019ae000-0000-7000-8000-000000000093",
        "legalName": "Demo Marketplace SAS",
        "nit": "999000111-4",
        "address": "Calle 10 # 00-00, oficina 101 (synthetic address)",
        "city": "Medellín",
        "effectiveFrom": "2026-12-02T15:05:00Z",
        "createdBy": "019ac7a0-0000-7000-8000-000000000101",
        "createdByKind": "person"
      }
    ]
  }
}
```

## `POST /api/v1/pricing/agent`

**Define una versión nueva de los datos del agente de retención**

Agrega una versión de los datos de la organización como agente de retención: razón social, NIT, dirección y ciudad. Las reglas de retención se activan solo cuando existen estos datos, y cada resumen de retenciones lleva la versión vigente cuando se genera. Responde 201 con la versión nueva.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `pricing.manage`; una sesión o un token de API | opcional | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `address` | string, obligatorio | La dirección de la organización: 200 caracteres como mucho, no en blanco; los espacios a su alrededor se quitan. |
| `city` | string, obligatorio | La ciudad de la dirección: 100 caracteres como mucho, no en blanco; los espacios a su alrededor se quitan. Los resúmenes de retenciones la llevan como su `city`. |
| `legalName` | string, obligatorio | La razón social de la organización: 200 caracteres como mucho, no en blanco; los espacios a su alrededor se quitan. |
| `nit` | string, obligatorio | El NIT de la organización, de 40 caracteres como mucho: de 5 a 15 dígitos y el dígito de verificación que da el número, con o sin un guion entre ellos; los puntos y los espacios se quitan. Se guarda como los dígitos, un guion y el dígito de verificación, como en 999000222-3. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `address` | string | La dirección de la organización. |
| `city` | string | La ciudad de la dirección. |
| `createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión; un resumen de retenciones lleva la versión vigente cuando se genera. |
| `id` | string (uuid) | El identificador de la versión. |
| `legalName` | string | La razón social de la organización. |
| `nit` | string | El NIT de la organización: los dígitos, un guion y el dígito de verificación. |

**Errores**

Propios: [`document-invalid`](../problems.md#document-invalid) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave opcional.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/pricing/agent" \
  --data-binary @- <<'JSON'
{
  "legalName": "Demo Marketplace SAS",
  "nit": "999000111-4",
  "address": "Calle 10 # 00-00, oficina 102 (synthetic address)",
  "city": "Medellín"
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000094",
  "legalName": "Demo Marketplace SAS",
  "nit": "999000111-4",
  "address": "Calle 10 # 00-00, oficina 102 (synthetic address)",
  "city": "Medellín",
  "effectiveFrom": "2026-12-02T15:14:55Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

## `POST /api/v1/pricing/fee`

**Define una versión nueva de la comisión de la organización**

Agrega una versión de la comisión que pagan los comercios de la organización sobre cada pago entrante del riel simulado de pagos inmediatos: su porcentaje del monto del pago, redondeado con la mitad hacia arriba, más una parte fija, y la suma subida al mínimo y bajada al máximo cuando se dan. Con `enabled` en false, la versión termina la comisión: los comercios no pagan ninguna, salvo que tengan activa una excepción propia. Una versión se aplica a los pagos acreditados desde su `effectiveFrom`; los clientes nunca pagan comisión. Responde 201 con la versión nueva.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `pricing.manage`; una sesión o un token de API | opcional | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `enabled` | boolean | Si la versión define una comisión; true si se omite. False la termina: para la comisión de la organización, los comercios sin una excepción activa no pagan ninguna; para una excepción, la comisión de la organización, si está activa, se le aplica otra vez al comercio. |
| `fixedAmount` | integer (int64) | La parte fija de la comisión, sumada a lo que da el porcentaje, en la unidad menor de su moneda: de 0 a 999.999.999.999.999. Obligatoria mientras `enabled` sea true; una versión con `enabled` en false no guarda ninguna. |
| `maximumAmount` | integer (int64) | El monto al que se baja la comisión cuando el porcentaje y la parte fija dan más, en la unidad menor de su moneda: de 0 a 999.999.999.999.999. Sin máximo si se omite; una versión con `enabled` en false no guarda ninguno. |
| `minimumAmount` | integer (int64) | El monto al que se sube la comisión cuando el porcentaje y la parte fija dan menos, en la unidad menor de su moneda: de 0 a 999.999.999.999.999, y no por encima de `maximumAmount`. Sin mínimo si se omite; una versión con `enabled` en false no guarda ninguno. |
| `rail` | string | El riel al que corresponde la comisión; `instant` si se omite. `instant`: el riel simulado de pagos inmediatos. |
| `rate` | integer (int32) | El porcentaje de la comisión sobre el monto del pago, en milésimas de punto porcentual (1200 es 1,2 %): de 0 a 100.000. Obligatorio mientras `enabled` sea true; una versión con `enabled` en false no guarda ninguno. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `enabled` | boolean | Si la versión define una comisión. False la termina: para la comisión de la organización, los comercios sin una excepción activa no pagan ninguna; para una excepción, la comisión de la organización, si está activa, se le aplica otra vez al comercio. |
| `fixedAmount` | integer (int64) | La parte fija de la comisión, sumada a lo que da el porcentaje, en la unidad menor de su moneda; null cuando `enabled` es false. |
| `id` | string (uuid) | El identificador de la versión. |
| `maximumAmount` | integer (int64) | El monto al que se baja la comisión cuando el porcentaje y la parte fija dan más, en la unidad menor de su moneda; null cuando no hay ninguno. |
| `minimumAmount` | integer (int64) | El monto al que se sube la comisión cuando el porcentaje y la parte fija dan menos, en la unidad menor de su moneda; null cuando no hay ninguno. |
| `rail` | string | El riel al que corresponde la comisión. `instant`: el riel simulado de pagos inmediatos. |
| `rate` | integer (int32) | El porcentaje de la comisión sobre el monto del pago, en milésimas de punto porcentual (1200 es 1,2 %); null cuando `enabled` es false. |
| `walletId` | string (uuid) | El identificador de la billetera del comercio, para la excepción de un comercio; null para la comisión de la organización. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave opcional.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/pricing/fee" \
  --data-binary @- <<'JSON'
{
  "rail": "instant",
  "rate": 1300,
  "fixedAmount": 30000,
  "minimumAmount": 50000,
  "maximumAmount": 5000000,
  "enabled": true
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000095",
  "rail": "instant",
  "walletId": null,
  "enabled": true,
  "rate": 1300,
  "fixedAmount": 30000,
  "minimumAmount": 50000,
  "maximumAmount": 5000000,
  "currency": "COP",
  "effectiveFrom": "2026-12-02T15:15:00Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

## `POST /api/v1/pricing/release`

**Define una versión nueva del plazo de liberación de la organización**

Agrega una versión de cuánto tiempo queda apartado con una reserva el dinero de un comercio que viene de un pago entrante, después de que el pago se acredita, para cada comercio cuyo plazo propio no está activo. El plazo de la organización siempre está activo: 0 deja el dinero disponible de inmediato, como está antes de que exista alguna versión. Una versión se aplica a los pagos acreditados desde su `effectiveFrom`, y el dinero de los clientes nunca se aparta. Responde 201 con la versión nueva.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `pricing.manage`; una sesión o un token de API | opcional | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `delaySeconds` | integer (int32) | Cuánto tiempo queda apartado el dinero de un comercio que viene de un pago después de que el pago se acredita, en segundos: 0 para disponible de inmediato, o de 60 a 2.592.000 (de un minuto a 30 días). Obligatorio mientras `enabled` sea true; una versión con `enabled` en false no guarda ninguno. |
| `enabled` | boolean | Si la versión define un plazo; true si se omite. El plazo de la organización siempre está activo, así que para él se rechaza false; para un comercio, false termina su excepción, y el plazo de la organización se aplica otra vez. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `delaySeconds` | integer (int32) | Cuánto tiempo queda apartado el dinero de un comercio que viene de un pago después de que el pago se acredita, en segundos: 0 para disponible de inmediato, o de 60 a 2.592.000 (de un minuto a 30 días). Null cuando `enabled` es false. |
| `effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `enabled` | boolean | Si la versión define un plazo. Siempre true para el de la organización; false termina la excepción de un comercio, y el plazo de la organización se aplica otra vez. |
| `id` | string (uuid) | El identificador de la versión. |
| `walletId` | string (uuid) | El identificador de la billetera del comercio, para la excepción de un comercio; null para el plazo de la organización. |

**Errores**

Propios: [`release-delay-out-of-range`](../problems.md#release-delay-out-of-range) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave opcional.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/pricing/release" \
  -d '{"delaySeconds":172800,"enabled":true}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000096",
  "walletId": null,
  "enabled": true,
  "delaySeconds": 172800,
  "effectiveFrom": "2026-12-02T15:15:10Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

## `POST /api/v1/pricing/vat`

**Define una versión nueva del porcentaje de IVA sobre la comisión**

Agrega una versión del porcentaje de IVA que se cobra junto con la comisión: su porcentaje de la comisión cobrada, redondeado con la mitad hacia arriba, en cada pago que paga una comisión. Se admite cero; antes de que exista alguna versión, no se cobra IVA. Una versión se aplica a los pagos acreditados desde su `effectiveFrom`. Responde 201 con la versión nueva.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `pricing.manage`; una sesión o un token de API | opcional | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `rate` | integer (int32), obligatorio | El porcentaje de IVA sobre la comisión, en milésimas de punto porcentual (1200 es 1,2 %): de 0 a 100.000. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `id` | string (uuid) | El identificador de la versión. |
| `rate` | integer (int32) | El porcentaje de IVA sobre la comisión, en milésimas de punto porcentual (1200 es 1,2 %). |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave opcional.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/pricing/vat" \
  -d '{"rate":19000}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000097",
  "rate": 19000,
  "effectiveFrom": "2026-12-02T15:15:05Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

## `POST /api/v1/pricing/withholdings`

**Crea una regla de retención**

Crea una regla de retención con su primera versión: una regla activa retiene su porcentaje del monto de cada pago entrante que recibe un comercio, redondeado con la mitad hacia arriba. La regla queda activa salvo que `enabled` sea false. Una regla se activa solo cuando existen los datos de la organización como agente de retención, como mucho 10 reglas están activas a la vez, y sus porcentajes suman como mucho 100 %. La versión se aplica a los pagos acreditados desde su `effectiveFrom`. Responde 201 con la regla.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `pricing.manage`; una sesión o un token de API | opcional | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `enabled` | boolean | Si la regla está activa; true si se omite. |
| `name` | string, obligatorio | El nombre de la regla, que los resúmenes de retenciones llevan como concepto de una línea: 120 caracteres como mucho, no en blanco; los espacios a su alrededor se quitan. |
| `rate` | integer (int32), obligatorio | El porcentaje de la regla sobre el monto de cada pago, en milésimas de punto porcentual (1200 es 1,2 %): de 1 a 100.000. |
| `tax` | string, obligatorio | El impuesto a título del cual retiene la regla, la etiqueta que lleva en los resúmenes de retenciones; nunca cambia. `income`: renta; `vat`: IVA; `ica`: ICA. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `createdAt` | string (date-time) | Cuándo se creó la regla. |
| `createdBy` | string (uuid) | Quién creó la regla: el identificador de un miembro o el de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `current` | object | La versión vigente: la más reciente. |
| `current.createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `current.createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `current.effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `current.enabled` | boolean | Si la regla está activa en esta versión. |
| `current.id` | string (uuid) | El identificador de la versión. |
| `current.name` | string | El nombre de la regla en esta versión, que los resúmenes de retenciones llevan como concepto de una línea. |
| `current.rate` | integer (int32) | El porcentaje de la regla sobre el monto de cada pago en esta versión, en milésimas de punto porcentual (1200 es 1,2 %). |
| `current.ruleId` | string (uuid) | El identificador de la regla de la versión. |
| `id` | string (uuid) | El identificador de la regla. |
| `tax` | string | El impuesto a título del cual retiene la regla, la etiqueta que lleva en los resúmenes de retenciones; nunca cambia. `income`: renta; `vat`: IVA; `ica`: ICA. |
| `versions` | object[] | Cada versión de la regla, primero la más reciente. |
| `versions[].createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `versions[].createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `versions[].effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `versions[].enabled` | boolean | Si la regla está activa en esta versión. |
| `versions[].id` | string (uuid) | El identificador de la versión. |
| `versions[].name` | string | El nombre de la regla en esta versión, que los resúmenes de retenciones llevan como concepto de una línea. |
| `versions[].rate` | integer (int32) | El porcentaje de la regla sobre el monto de cada pago en esta versión, en milésimas de punto porcentual (1200 es 1,2 %). |
| `versions[].ruleId` | string (uuid) | El identificador de la regla de la versión. |

**Errores**

Propios: [`withholding-agent-required`](../problems.md#withholding-agent-required) (422), [`too-many-withholding-rules`](../problems.md#too-many-withholding-rules) (422), [`withholding-rates-exceed-total`](../problems.md#withholding-rates-exceed-total) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave opcional.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/pricing/withholdings" \
  --data-binary @- <<'JSON'
{
  "name": "Example withholding of industry and commerce tax",
  "tax": "ica",
  "rate": 700,
  "enabled": true
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000098",
  "tax": "ica",
  "createdAt": "2026-12-02T15:15:15Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "current": {
    "id": "019ae000-0000-7000-8000-000000000099",
    "ruleId": "019ae000-0000-7000-8000-000000000098",
    "name": "Example withholding of industry and commerce tax",
    "rate": 700,
    "enabled": true,
    "effectiveFrom": "2026-12-02T15:15:15Z",
    "createdBy": "019ae000-0000-7000-8000-000000000003",
    "createdByKind": "token"
  },
  "versions": [
    {
      "id": "019ae000-0000-7000-8000-000000000099",
      "ruleId": "019ae000-0000-7000-8000-000000000098",
      "name": "Example withholding of industry and commerce tax",
      "rate": 700,
      "enabled": true,
      "effectiveFrom": "2026-12-02T15:15:15Z",
      "createdBy": "019ae000-0000-7000-8000-000000000003",
      "createdByKind": "token"
    }
  ]
}
```

## `POST /api/v1/pricing/withholdings/{ruleId}/versions`

**Define una versión nueva de una regla de retención**

Agrega una versión de una regla de retención: su nombre, su porcentaje y si está activa; su impuesto nunca cambia. Una versión con `enabled` en true sigue los mismos límites que una regla nueva: existen los datos del agente de retención, como mucho 10 reglas están activas a la vez, y sus porcentajes suman como mucho 100 %. La versión se aplica a los pagos acreditados desde su `effectiveFrom`. Responde 201 con la regla, con la versión nueva como su `current`.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `pricing.manage`; una sesión o un token de API | opcional | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `ruleId` | ruta | string (uuid), obligatorio | El identificador de la regla de retención. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `enabled` | boolean, obligatorio | Si la regla está activa a partir de esta versión. |
| `name` | string, obligatorio | El nombre de la regla a partir de esta versión: 120 caracteres como mucho, no en blanco; los espacios a su alrededor se quitan. |
| `rate` | integer (int32), obligatorio | El porcentaje de la regla a partir de esta versión, en milésimas de punto porcentual (1200 es 1,2 %): de 1 a 100.000. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `createdAt` | string (date-time) | Cuándo se creó la regla. |
| `createdBy` | string (uuid) | Quién creó la regla: el identificador de un miembro o el de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `current` | object | La versión vigente: la más reciente. |
| `current.createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `current.createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `current.effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `current.enabled` | boolean | Si la regla está activa en esta versión. |
| `current.id` | string (uuid) | El identificador de la versión. |
| `current.name` | string | El nombre de la regla en esta versión, que los resúmenes de retenciones llevan como concepto de una línea. |
| `current.rate` | integer (int32) | El porcentaje de la regla sobre el monto de cada pago en esta versión, en milésimas de punto porcentual (1200 es 1,2 %). |
| `current.ruleId` | string (uuid) | El identificador de la regla de la versión. |
| `id` | string (uuid) | El identificador de la regla. |
| `tax` | string | El impuesto a título del cual retiene la regla, la etiqueta que lleva en los resúmenes de retenciones; nunca cambia. `income`: renta; `vat`: IVA; `ica`: ICA. |
| `versions` | object[] | Cada versión de la regla, primero la más reciente. |
| `versions[].createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `versions[].createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `versions[].effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `versions[].enabled` | boolean | Si la regla está activa en esta versión. |
| `versions[].id` | string (uuid) | El identificador de la versión. |
| `versions[].name` | string | El nombre de la regla en esta versión, que los resúmenes de retenciones llevan como concepto de una línea. |
| `versions[].rate` | integer (int32) | El porcentaje de la regla sobre el monto de cada pago en esta versión, en milésimas de punto porcentual (1200 es 1,2 %). |
| `versions[].ruleId` | string (uuid) | El identificador de la regla de la versión. |

**Errores**

Propios: [`withholding-rule-not-found`](../problems.md#withholding-rule-not-found) (404), [`withholding-agent-required`](../problems.md#withholding-agent-required) (422), [`too-many-withholding-rules`](../problems.md#too-many-withholding-rules) (422), [`withholding-rates-exceed-total`](../problems.md#withholding-rates-exceed-total) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave opcional.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/pricing/withholdings/019ae000-0000-7000-8000-000000000098/versions" \
  --data-binary @- <<'JSON'
{
  "name": "Example withholding of industry and commerce tax",
  "rate": 966,
  "enabled": true
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000098",
  "tax": "ica",
  "createdAt": "2026-12-02T15:15:15Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "current": {
    "id": "019ae000-0000-7000-8000-000000000100",
    "ruleId": "019ae000-0000-7000-8000-000000000098",
    "name": "Example withholding of industry and commerce tax",
    "rate": 966,
    "enabled": true,
    "effectiveFrom": "2026-12-02T15:15:20Z",
    "createdBy": "019ae000-0000-7000-8000-000000000003",
    "createdByKind": "token"
  },
  "versions": [
    {
      "id": "019ae000-0000-7000-8000-000000000100",
      "ruleId": "019ae000-0000-7000-8000-000000000098",
      "name": "Example withholding of industry and commerce tax",
      "rate": 966,
      "enabled": true,
      "effectiveFrom": "2026-12-02T15:15:20Z",
      "createdBy": "019ae000-0000-7000-8000-000000000003",
      "createdByKind": "token"
    },
    {
      "id": "019ae000-0000-7000-8000-000000000099",
      "ruleId": "019ae000-0000-7000-8000-000000000098",
      "name": "Example withholding of industry and commerce tax",
      "rate": 700,
      "enabled": true,
      "effectiveFrom": "2026-12-02T15:15:15Z",
      "createdBy": "019ae000-0000-7000-8000-000000000003",
      "createdByKind": "token"
    }
  ]
}
```

## `GET /api/v1/wallets/{walletId}/pricing`

**Lee las excepciones de tarifas de un comercio y lo que se aplica ahora**

Lee las excepciones de un comercio a la comisión y al plazo de liberación de la organización, cada una con su historial, y lo que se le aplica ahora al comercio: su excepción mientras está activa; si no, el valor general de la organización mientras está activo; si no, nada.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `pricing.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `walletId` | ruta | string (uuid), obligatorio | El identificador de la billetera del comercio. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `fee` | object | La comisión del comercio: su excepción y lo que se aplica ahora. |
| `fee.effective` | object | La comisión que se le aplica ahora al comercio. |
| `fee.effective.source` | string | De dónde viene la comisión que se aplica ahora. `merchant`: la excepción del comercio; `organization`: la comisión de la organización; `none`: no se aplica ninguna comisión. |
| `fee.effective.tariff` | object | La versión que se aplica ahora; null cuando `source` es `none`. |
| `fee.effective.tariff.createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `fee.effective.tariff.createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `fee.effective.tariff.currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `fee.effective.tariff.effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `fee.effective.tariff.enabled` | boolean | Si la versión define una comisión. False la termina: para la comisión de la organización, los comercios sin una excepción activa no pagan ninguna; para una excepción, la comisión de la organización, si está activa, se le aplica otra vez al comercio. |
| `fee.effective.tariff.fixedAmount` | integer (int64) | La parte fija de la comisión, sumada a lo que da el porcentaje, en la unidad menor de su moneda; null cuando `enabled` es false. |
| `fee.effective.tariff.id` | string (uuid) | El identificador de la versión. |
| `fee.effective.tariff.maximumAmount` | integer (int64) | El monto al que se baja la comisión cuando el porcentaje y la parte fija dan más, en la unidad menor de su moneda; null cuando no hay ninguno. |
| `fee.effective.tariff.minimumAmount` | integer (int64) | El monto al que se sube la comisión cuando el porcentaje y la parte fija dan menos, en la unidad menor de su moneda; null cuando no hay ninguno. |
| `fee.effective.tariff.rail` | string | El riel al que corresponde la comisión. `instant`: el riel simulado de pagos inmediatos. |
| `fee.effective.tariff.rate` | integer (int32) | El porcentaje de la comisión sobre el monto del pago, en milésimas de punto porcentual (1200 es 1,2 %); null cuando `enabled` es false. |
| `fee.effective.tariff.walletId` | string (uuid) | El identificador de la billetera del comercio, para la excepción de un comercio; null para la comisión de la organización. |
| `fee.exception` | object | La excepción del comercio a la comisión de la organización, con su historial. |
| `fee.exception.current` | object | La versión vigente: la más reciente; null cuando nunca hubo una. |
| `fee.exception.current.createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `fee.exception.current.createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `fee.exception.current.currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `fee.exception.current.effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `fee.exception.current.enabled` | boolean | Si la versión define una comisión. False la termina: para la comisión de la organización, los comercios sin una excepción activa no pagan ninguna; para una excepción, la comisión de la organización, si está activa, se le aplica otra vez al comercio. |
| `fee.exception.current.fixedAmount` | integer (int64) | La parte fija de la comisión, sumada a lo que da el porcentaje, en la unidad menor de su moneda; null cuando `enabled` es false. |
| `fee.exception.current.id` | string (uuid) | El identificador de la versión. |
| `fee.exception.current.maximumAmount` | integer (int64) | El monto al que se baja la comisión cuando el porcentaje y la parte fija dan más, en la unidad menor de su moneda; null cuando no hay ninguno. |
| `fee.exception.current.minimumAmount` | integer (int64) | El monto al que se sube la comisión cuando el porcentaje y la parte fija dan menos, en la unidad menor de su moneda; null cuando no hay ninguno. |
| `fee.exception.current.rail` | string | El riel al que corresponde la comisión. `instant`: el riel simulado de pagos inmediatos. |
| `fee.exception.current.rate` | integer (int32) | El porcentaje de la comisión sobre el monto del pago, en milésimas de punto porcentual (1200 es 1,2 %); null cuando `enabled` es false. |
| `fee.exception.current.walletId` | string (uuid) | El identificador de la billetera del comercio, para la excepción de un comercio; null para la comisión de la organización. |
| `fee.exception.versions` | object[] | Cada versión, primero la más reciente. |
| `fee.exception.versions[].createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `fee.exception.versions[].createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `fee.exception.versions[].currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `fee.exception.versions[].effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `fee.exception.versions[].enabled` | boolean | Si la versión define una comisión. False la termina: para la comisión de la organización, los comercios sin una excepción activa no pagan ninguna; para una excepción, la comisión de la organización, si está activa, se le aplica otra vez al comercio. |
| `fee.exception.versions[].fixedAmount` | integer (int64) | La parte fija de la comisión, sumada a lo que da el porcentaje, en la unidad menor de su moneda; null cuando `enabled` es false. |
| `fee.exception.versions[].id` | string (uuid) | El identificador de la versión. |
| `fee.exception.versions[].maximumAmount` | integer (int64) | El monto al que se baja la comisión cuando el porcentaje y la parte fija dan más, en la unidad menor de su moneda; null cuando no hay ninguno. |
| `fee.exception.versions[].minimumAmount` | integer (int64) | El monto al que se sube la comisión cuando el porcentaje y la parte fija dan menos, en la unidad menor de su moneda; null cuando no hay ninguno. |
| `fee.exception.versions[].rail` | string | El riel al que corresponde la comisión. `instant`: el riel simulado de pagos inmediatos. |
| `fee.exception.versions[].rate` | integer (int32) | El porcentaje de la comisión sobre el monto del pago, en milésimas de punto porcentual (1200 es 1,2 %); null cuando `enabled` es false. |
| `fee.exception.versions[].walletId` | string (uuid) | El identificador de la billetera del comercio, para la excepción de un comercio; null para la comisión de la organización. |
| `release` | object | El plazo de liberación del comercio: su excepción y lo que se aplica ahora. |
| `release.effective` | object | El plazo de liberación que se le aplica ahora al comercio. |
| `release.effective.delay` | object | La versión que se aplica ahora; null cuando `source` es `none`. |
| `release.effective.delay.createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `release.effective.delay.createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `release.effective.delay.delaySeconds` | integer (int32) | Cuánto tiempo queda apartado el dinero de un comercio que viene de un pago después de que el pago se acredita, en segundos: 0 para disponible de inmediato, o de 60 a 2.592.000 (de un minuto a 30 días). Null cuando `enabled` es false. |
| `release.effective.delay.effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `release.effective.delay.enabled` | boolean | Si la versión define un plazo. Siempre true para el de la organización; false termina la excepción de un comercio, y el plazo de la organización se aplica otra vez. |
| `release.effective.delay.id` | string (uuid) | El identificador de la versión. |
| `release.effective.delay.walletId` | string (uuid) | El identificador de la billetera del comercio, para la excepción de un comercio; null para el plazo de la organización. |
| `release.effective.source` | string | De dónde viene el plazo de liberación que se aplica ahora. `merchant`: la excepción del comercio; `organization`: el plazo de la organización; `none`: el comercio no tiene ninguna excepción activa y la organización no tiene plazo, así que el dinero está disponible de inmediato. |
| `release.exception` | object | La excepción del comercio al plazo de liberación de la organización, con su historial. |
| `release.exception.current` | object | La versión vigente: la más reciente; null cuando nunca hubo una. |
| `release.exception.current.createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `release.exception.current.createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `release.exception.current.delaySeconds` | integer (int32) | Cuánto tiempo queda apartado el dinero de un comercio que viene de un pago después de que el pago se acredita, en segundos: 0 para disponible de inmediato, o de 60 a 2.592.000 (de un minuto a 30 días). Null cuando `enabled` es false. |
| `release.exception.current.effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `release.exception.current.enabled` | boolean | Si la versión define un plazo. Siempre true para el de la organización; false termina la excepción de un comercio, y el plazo de la organización se aplica otra vez. |
| `release.exception.current.id` | string (uuid) | El identificador de la versión. |
| `release.exception.current.walletId` | string (uuid) | El identificador de la billetera del comercio, para la excepción de un comercio; null para el plazo de la organización. |
| `release.exception.versions` | object[] | Cada versión, primero la más reciente. |
| `release.exception.versions[].createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `release.exception.versions[].createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `release.exception.versions[].delaySeconds` | integer (int32) | Cuánto tiempo queda apartado el dinero de un comercio que viene de un pago después de que el pago se acredita, en segundos: 0 para disponible de inmediato, o de 60 a 2.592.000 (de un minuto a 30 días). Null cuando `enabled` es false. |
| `release.exception.versions[].effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `release.exception.versions[].enabled` | boolean | Si la versión define un plazo. Siempre true para el de la organización; false termina la excepción de un comercio, y el plazo de la organización se aplica otra vez. |
| `release.exception.versions[].id` | string (uuid) | El identificador de la versión. |
| `release.exception.versions[].walletId` | string (uuid) | El identificador de la billetera del comercio, para la excepción de un comercio; null para el plazo de la organización. |
| `walletId` | string (uuid) | El identificador de la billetera del comercio. |

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`wallet-not-a-merchant`](../problems.md#wallet-not-a-merchant) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000052/pricing"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "walletId": "019ae000-0000-7000-8000-000000000052",
  "fee": {
    "exception": {
      "current": null,
      "versions": []
    },
    "effective": {
      "source": "organization",
      "tariff": {
        "id": "019ae000-0000-7000-8000-000000000095",
        "rail": "instant",
        "walletId": null,
        "enabled": true,
        "rate": 1300,
        "fixedAmount": 30000,
        "minimumAmount": 50000,
        "maximumAmount": 5000000,
        "currency": "COP",
        "effectiveFrom": "2026-12-02T15:15:00Z",
        "createdBy": "019ae000-0000-7000-8000-000000000003",
        "createdByKind": "token"
      }
    }
  },
  "release": {
    "exception": {
      "current": null,
      "versions": []
    },
    "effective": {
      "source": "organization",
      "delay": {
        "id": "019ae000-0000-7000-8000-000000000096",
        "walletId": null,
        "enabled": true,
        "delaySeconds": 172800,
        "effectiveFrom": "2026-12-02T15:15:10Z",
        "createdBy": "019ae000-0000-7000-8000-000000000003",
        "createdByKind": "token"
      }
    }
  }
}
```

## `POST /api/v1/wallets/{walletId}/pricing/fee`

**Define una versión nueva de la excepción de comisión de un comercio**

Agrega una versión de la excepción del comercio a la comisión de la organización, que reemplaza por completo el valor general mientras está activa: su porcentaje del monto del pago, redondeado con la mitad hacia arriba, más una parte fija, y la suma subida al mínimo y bajada al máximo cuando se dan. Con `enabled` en false, la excepción termina, y la comisión de la organización, si está activa, se le aplica otra vez al comercio. Una versión se aplica a los pagos acreditados desde su `effectiveFrom`. Responde 201 con la versión nueva.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `pricing.manage`; una sesión o un token de API | opcional | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `walletId` | ruta | string (uuid), obligatorio | El identificador de la billetera del comercio. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `enabled` | boolean | Si la versión define una comisión; true si se omite. False la termina: para la comisión de la organización, los comercios sin una excepción activa no pagan ninguna; para una excepción, la comisión de la organización, si está activa, se le aplica otra vez al comercio. |
| `fixedAmount` | integer (int64) | La parte fija de la comisión, sumada a lo que da el porcentaje, en la unidad menor de su moneda: de 0 a 999.999.999.999.999. Obligatoria mientras `enabled` sea true; una versión con `enabled` en false no guarda ninguna. |
| `maximumAmount` | integer (int64) | El monto al que se baja la comisión cuando el porcentaje y la parte fija dan más, en la unidad menor de su moneda: de 0 a 999.999.999.999.999. Sin máximo si se omite; una versión con `enabled` en false no guarda ninguno. |
| `minimumAmount` | integer (int64) | El monto al que se sube la comisión cuando el porcentaje y la parte fija dan menos, en la unidad menor de su moneda: de 0 a 999.999.999.999.999, y no por encima de `maximumAmount`. Sin mínimo si se omite; una versión con `enabled` en false no guarda ninguno. |
| `rail` | string | El riel al que corresponde la comisión; `instant` si se omite. `instant`: el riel simulado de pagos inmediatos. |
| `rate` | integer (int32) | El porcentaje de la comisión sobre el monto del pago, en milésimas de punto porcentual (1200 es 1,2 %): de 0 a 100.000. Obligatorio mientras `enabled` sea true; una versión con `enabled` en false no guarda ninguno. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `enabled` | boolean | Si la versión define una comisión. False la termina: para la comisión de la organización, los comercios sin una excepción activa no pagan ninguna; para una excepción, la comisión de la organización, si está activa, se le aplica otra vez al comercio. |
| `fixedAmount` | integer (int64) | La parte fija de la comisión, sumada a lo que da el porcentaje, en la unidad menor de su moneda; null cuando `enabled` es false. |
| `id` | string (uuid) | El identificador de la versión. |
| `maximumAmount` | integer (int64) | El monto al que se baja la comisión cuando el porcentaje y la parte fija dan más, en la unidad menor de su moneda; null cuando no hay ninguno. |
| `minimumAmount` | integer (int64) | El monto al que se sube la comisión cuando el porcentaje y la parte fija dan menos, en la unidad menor de su moneda; null cuando no hay ninguno. |
| `rail` | string | El riel al que corresponde la comisión. `instant`: el riel simulado de pagos inmediatos. |
| `rate` | integer (int32) | El porcentaje de la comisión sobre el monto del pago, en milésimas de punto porcentual (1200 es 1,2 %); null cuando `enabled` es false. |
| `walletId` | string (uuid) | El identificador de la billetera del comercio, para la excepción de un comercio; null para la comisión de la organización. |

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`wallet-not-a-merchant`](../problems.md#wallet-not-a-merchant) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave opcional.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/wallets/019ae000-0000-7000-8000-000000000052/pricing/fee" \
  -d '{"rail":"instant","rate":1000,"fixedAmount":0,"enabled":true}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000101",
  "rail": "instant",
  "walletId": "019ae000-0000-7000-8000-000000000052",
  "enabled": true,
  "rate": 1000,
  "fixedAmount": 0,
  "minimumAmount": null,
  "maximumAmount": null,
  "currency": "COP",
  "effectiveFrom": "2026-12-02T15:15:30Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

## `POST /api/v1/wallets/{walletId}/pricing/release`

**Define una versión nueva del plazo de liberación de un comercio**

Agrega una versión del plazo de liberación propio del comercio, que reemplaza el de la organización mientras está activo: cuánto tiempo queda apartado con una reserva su dinero de un pago entrante después de que el pago se acredita, 0 para disponible de inmediato. Con `enabled` en false, la excepción termina y el plazo de la organización se aplica otra vez. Una versión se aplica a los pagos acreditados desde su `effectiveFrom`. Responde 201 con la versión nueva.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `pricing.manage`; una sesión o un token de API | opcional | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `walletId` | ruta | string (uuid), obligatorio | El identificador de la billetera del comercio. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `delaySeconds` | integer (int32) | Cuánto tiempo queda apartado el dinero de un comercio que viene de un pago después de que el pago se acredita, en segundos: 0 para disponible de inmediato, o de 60 a 2.592.000 (de un minuto a 30 días). Obligatorio mientras `enabled` sea true; una versión con `enabled` en false no guarda ninguno. |
| `enabled` | boolean | Si la versión define un plazo; true si se omite. El plazo de la organización siempre está activo, así que para él se rechaza false; para un comercio, false termina su excepción, y el plazo de la organización se aplica otra vez. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `createdBy` | string (uuid) | Quién definió la versión: el identificador de un miembro o el de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `delaySeconds` | integer (int32) | Cuánto tiempo queda apartado el dinero de un comercio que viene de un pago después de que el pago se acredita, en segundos: 0 para disponible de inmediato, o de 60 a 2.592.000 (de un minuto a 30 días). Null cuando `enabled` es false. |
| `effectiveFrom` | string (date-time) | Cuándo entra en vigor la versión: se aplica a los pagos acreditados desde entonces, hasta que entra en vigor una versión más reciente. |
| `enabled` | boolean | Si la versión define un plazo. Siempre true para el de la organización; false termina la excepción de un comercio, y el plazo de la organización se aplica otra vez. |
| `id` | string (uuid) | El identificador de la versión. |
| `walletId` | string (uuid) | El identificador de la billetera del comercio, para la excepción de un comercio; null para el plazo de la organización. |

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`wallet-not-a-merchant`](../problems.md#wallet-not-a-merchant) (422), [`release-delay-out-of-range`](../problems.md#release-delay-out-of-range) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave opcional.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/wallets/019ae000-0000-7000-8000-000000000052/pricing/release" \
  -d '{"delaySeconds":259200,"enabled":true}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000102",
  "walletId": "019ae000-0000-7000-8000-000000000052",
  "enabled": true,
  "delaySeconds": 259200,
  "effectiveFrom": "2026-12-02T15:15:35Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```
