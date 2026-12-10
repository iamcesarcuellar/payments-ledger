# Referencia de la API

[English](../../../api/reference/README.md) <!-- source: sha256 598b14f6f056a3b9 -->

Lo que hace cada operación de la API, quién puede llamarla, lo que lee y lo que responde, campo por campo, sus errores propios y un ejemplo de una llamada que respondió una pila con los datos de demostración. Es para quien escribe un programa cliente de la API. La [guía](../README.md) dice cómo autenticarse, elegir la organización, reintentar sin riesgo y paginar, y corre sus ejemplos contra la pila local.

Cada página se escribe a partir del documento OpenAPI, [openapi.json](../openapi.json), que la API sirve en `/api/v1/openapi`, y de los ejemplos de [examples](../../../api/examples): `make api-reference` las escribe, y `make lint` falla cuando una página no es lo que dan el documento y los ejemplos. El mismo comando escribe el documento en español, `docs/es/api/openapi.json`.

## Convenciones

- Cada ruta está bajo `/api/v1`, salvo las dos que llama el riel simulado, bajo `/rail/v1`. Un cuerpo es JSON, y también una respuesta, salvo donde una operación dice otra cosa.
- Los montos son enteros JSON de la unidad menor de la moneda: centavos para COP y centavos de dólar para USD. Los porcentajes son enteros JSON en milésimas de punto porcentual: `1200` es 1,2 %.
- Los instantes van en ISO 8601 y en UTC. Un periodo es `[from, to)`: `from` incluido, `to` excluido.
- Una respuesta escribe como `null` un campo que no tiene valor: no lo omite.
- Cada error es un problema del RFC 9457, `application/problem+json`, cuyo `type` termina en `#` y su identificador: el [catálogo](../problems.md) dice cada uno.

## Recursos

| Recurso | Operaciones | Qué cubre |
| --- | --- | --- |
| [Cuentas](accounts.md) | 7 | El plan de cuentas y las monedas que lleva. |
| [Tokens de API](api-tokens.md) | 5 | Los tokens de API de la organización: creados en persona, mostrados una sola vez, revocados. |
| [Saldo](balance.md) | 1 | El saldo de la organización, por función de sistema de su plan y por moneda. |
| [Tablero](dashboard.md) | 2 | Lo que pide atención, y la actividad de los periodos recientes. |
| [Asientos](entries.md) | 5 | Asientos contables: registrados, leídos y reversados. |
| [Salud](health.md) | 1 | La salud del sistema: la bandeja de salida, los consumidores, las proyecciones y los trabajos. |
| [Reservas](holds.md) | 5 | Reservas que apartan dinero: creadas, capturadas, liberadas o vencidas. |
| [Invariantes](invariants.md) | 2 | Las reglas propias del libro mayor, evaluadas, con sus resultados y sus fallas. |
| [Miembros](members.md) | 6 | Los miembros de la organización, sus roles y las invitaciones que los convierten en miembros. |
| [Movimientos](movements.md) | 2 | Cada línea que movió una cuenta, leída de la proyección de movimientos. |
| [Organización](organization.md) | 4 | Las organizaciones de la persona y la activa. |
| [Llaves de pago](payment-keys.md) | 4 | Las llaves de una billetera en el riel simulado de pagos inmediatos, y sus códigos QR. |
| [Pagos](payments.md) | 6 | Los pagos entrantes por el riel simulado, sus devoluciones y sus reembolsos. |
| [Dispersiones](payouts.md) | 12 | Las dispersiones a cuentas bancarias, sus cuentas de destino y los lotes en los que viajan. |
| [Tarifas](pricing.md) | 10 | Comisiones, IVA, retenciones y el plazo de liberación, los de la organización y los de cada comercio. |
| [Riel](rail.md) | 2 | Las llamadas que hace el riel simulado de pagos inmediatos, cada mensaje firmado por un participante. |
| [Conciliación](reconciliation.md) | 12 | Archivos de liquidación, sus diferencias y ajustes, y el cuadre de la conciliación. |
| [Reportes](reports.md) | 7 | El extracto, el balance de prueba, la liquidación de un comercio y su resumen de retenciones. |
| [Sellos](seals.md) | 5 | El libro mayor sellado: lo que espera un sello, la cadena y su verificación. |
| [Bitácora de seguridad](security-trail.md) | 1 | Inicios de sesión, esperas, cierres de sesión, tokens, invitaciones, roles y decisiones: quién, cuándo, desde dónde. |
| [Sesión](session.md) | 7 | La creación de cuentas de usuario, el inicio y el cierre de sesión en el panel, y su token CSRF. |
| [Billeteras](wallets.md) | 6 | Billeteras de clientes y de comercios, sus titulares y sus documentos. |
| [Webhooks](webhooks.md) | 11 | Destinos del webhook, sus secretos y sus entregas. |

## Errores comunes a un tipo de operación

Además de sus errores propios, que lista su página, una operación puede responder los de su tipo:

| Tipo | Cuándo | Errores |
| --- | --- | --- |
| **Toda** | Toda operación | [`internal-error`](../problems.md#internal-error) (500) |
| **API** | Toda operación bajo `/api/v1` | [`too-many-requests`](../problems.md#too-many-requests) (429) |
| **Parámetros** | Tiene parámetros en su ruta o en su consulta | [`invalid-parameter`](../problems.md#invalid-parameter) (400) |
| **Cuerpo** | Lee un cuerpo | [`request-too-large`](../problems.md#request-too-large) (413) |
| **JSON** | Lee un cuerpo JSON | [`malformed-request`](../problems.md#malformed-request) (400), [`invalid-request`](../problems.md#invalid-request) (400) |
| **Credencial** | Pide una sesión o un token de API | [`authentication-required`](../problems.md#authentication-required) (401), [`token-invalid`](../problems.md#token-invalid) (401) |
| **Escritura** | Una escritura bajo `/api/v1`, enviada con una sesión o sin credencial | [`csrf-token-invalid`](../problems.md#csrf-token-invalid) (403) |
| **Permiso** | Pide un permiso | [`permission-denied`](../problems.md#permission-denied) (403) |
| **Persona** | Una persona la hace por sí misma, con una sesión | [`person-required`](../problems.md#person-required) (403) |
| **Organización** | Actúa sobre una organización, la de `Organization-Id` | [`organization-required`](../problems.md#organization-required) (400), [`organization-not-found`](../problems.md#organization-not-found) (404) |
| **Clave obligatoria** | Exige un `Idempotency-Key` | [`idempotency-key-required`](../problems.md#idempotency-key-required) (400), [`idempotency-key-invalid`](../problems.md#idempotency-key-invalid) (400), [`idempotency-key-reused`](../problems.md#idempotency-key-reused) (422) |
| **Clave opcional** | Lee un `Idempotency-Key` si se envía | [`idempotency-key-invalid`](../problems.md#idempotency-key-invalid) (400), [`idempotency-key-reused`](../problems.md#idempotency-key-reused) (422) |

## Ejemplos

- Cada ejemplo es una llamada que respondió la pila de pruebas, con los datos de demostración cargados: datos sintéticos, ambientados en Medellín. `make examples` los vuelve a grabar.
- Los identificadores y los instantes se reemplazan por unos fijos, en el orden en que aparecen por primera vez, para que dos grabaciones escriban los mismos archivos; las personas de la demostración conservan los suyos. Los secretos y las firmas son de mentira, y lo dicen.
- Los comandos usan las variables de la guía: `API` (`http://127.0.0.1:8700/api/v1`), `TOKEN`, un token de API de la organización, y `jar` con `ORG` para lo que solo puede hacer una persona que inició sesión.
