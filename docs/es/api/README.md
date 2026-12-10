# Guía de la API

[English](../../api/README.md) <!-- source: sha256 6ad7728b8591b520 -->

Cómo se usa la API del producto, para quien escribe un sistema que se conecta a ella. Todo lo que hace el panel, salvo
su sección Simulador, pasa por esta API, bajo `/api/v1`, y un sistema puede hacer lo mismo con un token de API de la
organización y los alcances que necesite, excepto lo que solo hace una persona. Hay una sola API: no hay un segundo
conjunto de rutas para los tokens. El documento OpenAPI se sirve en `/api/v1/openapi`; en cada operación nombra el
permiso que pide y si un token de API puede llamarla. [La referencia de la API](reference/README.md) muestra cada operación
de ese documento, con sus campos, sus errores y un ejemplo grabado de una llamada. Los errores están en
[problems.md](problems.md), y los eventos, en [docs/events](../events/README.md).

Los ejemplos corren contra la pila local con los datos de demostración (`make demo`), desde un shell con `curl` y las
herramientas de texto de siempre (`awk`, `grep`, `sed`, `cut`), que sacan un campo de una respuesta. Cada organización,
persona y cifra de los ejemplos es sintética.

```sh
API=http://127.0.0.1:8700/api/v1
```

En el clúster local ([El clúster local](../operations/cluster.md)) los mismos ejemplos corren por HTTPS, con
`API=https://payments-ledger.localhost:8704/api/v1` y, desde la carpeta del repositorio,
`export CURL_CA_BUNDLE=target/cluster/authority.crt`, para que curl confíe en el certificado que el clúster hizo para sí
mismo.

## Autenticación

Una solicitud se autentica con una de dos credenciales:

- **La sesión del panel**, una cookie que pone `POST /api/v1/auth/login`. Cada escritura con una sesión también envía el
  encabezado `X-XSRF-TOKEN` con el valor de la cookie `XSRF-TOKEN` (la pone `GET /api/v1/auth/csrf`), y solo en ese
  encabezado: un token en la cadena de consulta o en un formulario no cuenta. Por HTTPS, las dos cookies son Secure y
  llevan el prefijo `__Host-`: `__Host-ledger_session` y `__Host-XSRF-TOKEN`.
- **Un token de API**, en el encabezado `Authorization` con el esquema Bearer. Es una credencial de portador con
  alcances, propia de este producto: no es OAuth ni ningún otro estándar de autorización. Quien tenga el secreto puede
  usarlo, así que se guarda como una contraseña. Una solicitud con un token no necesita token CSRF ni cookie: una
  solicitud que lleva un encabezado Bearer se autentica solo con el token.

Un token desconocido, revocado o vencido se responde con `401` y el problema `token-invalid`, igual para los tres, a
propósito. Un `401 token-invalid`, `authentication-required` o `invalid-credentials` lleva
`WWW-Authenticate: Bearer realm="payments-ledger"`.

Una persona con sesión iniciada cambia su propia contraseña con `PUT /api/v1/me/password`, dando la actual y la nueva:
cada una de sus otras sesiones termina, y esta sigue. Una contraseña actual equivocada cuenta como un inicio de sesión
fallido. Una contraseña olvidada no tiene forma de recuperarse por la API (ADR 185).

### Límites

Las solicitudes se cuentan por sesión, por token de API, y por dirección del programa cliente para una solicitud que no
tenga ninguno de los dos, incluida una con un token equivocado: una sesión o un token tiene 300 solicitudes, que se
recuperan a 20 por segundo, y una dirección, 60, que se recuperan a una por segundo, en cada instancia de la API. Los
inicios de sesión fallidos se cuentan por cuenta de usuario y por dirección, y las creaciones de cuentas de usuario, por
dirección, en todas las instancias a la vez; pasados unos pocos, cada intento espera más, hasta un cuarto de hora para un
inicio de sesión. Pasado cualquier conteo, la respuesta es `429 too-many-requests`, con los segundos de espera en
`Retry-After` y en `retryAfter`.

El cuerpo de una solicitud tiene como mucho 1 MiB (`413 request-too-large`), un documento JSON anida como mucho 32
niveles, y cada lista que recibe una solicitud tiene un máximo (ADR 162). Una operación lee solo el tipo de contenido
que declara (`415` si no), y un método que no admite se responde con `405`.

### Cómo se crea un token

Los propietarios y los administradores crean tokens en el panel (Tokens) o por la API, en persona, con un nombre, unos
alcances y un vencimiento opcional: sin vencimiento, un token nunca vence. El secreto es `plt_` y 43 caracteres; se
muestra una sola vez, en la respuesta que crea el token, y el servidor guarda solo su SHA-256 y sus primeros 12
caracteres. Una repetición de la creación con la misma `Idempotency-Key` responde el mismo token sin su secreto.

```sh
# Sign in as the demo owner, with the CSRF token that the session's writes echo.
curl -s -c jar -b jar -o /dev/null "$API/auth/csrf"
curl -s -c jar -b jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H 'Content-Type: application/json' \
  -d '{"email":"demo@example.com","password":"password"}' -o /dev/null "$API/auth/login"
ORG=$(curl -s -b jar "$API/organizations" | grep -o '"id":"[^"]*","name":"Demo Marketplace SAS"' | cut -d'"' -f4)

# A token that reads the organization, its wallets, payments, payouts, entries and reports, and places holds, for 30 days.
EXPIRES=$(date -u -d "@$(( $(date +%s) + 30 * 86400 ))" +%Y-%m-%dT%H:%M:%SZ)
curl -s -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" \
  -H 'Content-Type: application/json' -H "Idempotency-Key: guide-token-$(date +%s)" \
  -d "{\"name\":\"guide-$(date +%s)\",\"scopes\":[\"organization.view\",\"wallets.view\",\"payments.view\",\"payouts.view\",\"entries.view\",\"reports.view\",\"holds.manage\"],\"expiresAt\":\"$EXPIRES\"}" \
  "$API/organization/tokens" | tee token.json
TOKEN=$(grep -o '"secret":"[^"]*"' token.json | cut -d'"' -f4) && rm token.json
```

Un token:

- actúa solo dentro de su propia organización. El encabezado `Organization-Id` se puede omitir; cualquier organización
  distinta de la suya se responde con `404 organization-not-found`, como para una persona que no es miembro;
- hace como mucho lo que permiten sus alcances, y como mucho lo que el miembro que lo creó puede hacer ahora: si el rol
  de ese miembro pierde un permiso, el token también lo pierde, y si el miembro sale de la organización, sus tokens se
  revocan;
- nunca tiene lo que solo hace una persona: gestionar los miembros y la propiedad de la organización, ver y gestionar los
  tokens de API, leer la bitácora de seguridad, y aprobar o rechazar un ajuste de la conciliación, cuya doble aprobación
  la hacen dos personas. Pedir uno de esos alcances se responde con `422 token-scope-people-only`, y pedir un alcance que
  el creador no tiene, con `403 token-scope-not-held`. `GET /api/v1/organization/tokens/scopes` lista los dos conjuntos.
  Tres códigos de permiso conservan nombres anteriores porque los tokens los guardan como alcances: `keys.view` y
  `keys.manage` (las llaves de una billetera) y `events.view` (la salud del sistema). Un token puede proponer un ajuste;
  ni el token ni la persona que lo creó aprueban esa propuesta;
- registra lo que hace a su propio nombre: el `recordedBy` de sus asientos, el `createdBy` de sus reservas y cada campo
  de ese tipo llevan el identificador del token, y cada uno viene con un campo `...Kind` que dice `person`, `token` o
  `system`. El identificador de un token es un UUID versión 8; el de una persona, uno versión 7; el del sistema, el UUID
  nulo;
- recuerda cuándo se usó por última vez, dato que se escribe como mucho una vez por minuto; se revoca (nunca se borra)
  con `POST /api/v1/organization/tokens/{tokenId}/revoke`.

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/organization"
curl -s -H "Authorization: Bearer $TOKEN" "$API/payments?limit=3"
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer plt_not-a-token" "$API/payments"   # 401
curl -s -H "Authorization: Bearer $TOKEN" "$API/organization/members"                              # permission-denied
```

### Roles y permisos

Cada miembro de una organización tiene un rol, y cada rol, un conjunto fijo de permisos. La última columna dice si un
token puede tener el permiso como alcance. `make reference` escribe esta tabla a partir del código, y `make lint` falla
cuando los dos difieren ([ADR 278](../adr/0278-lists-that-come-from-the-code.md)).

<!-- list: permissions -->
| Permiso | Qué permite | `owner` | `admin` | `operator` | `viewer` | Un token de API puede tenerlo |
| --- | --- | --- | --- | --- | --- | --- |
| `organization.view` | Ver la organización y sus parámetros. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `organization.rename` | Cambiar el nombre de la organización. | ✓ | ✓ |  |  | ✓ |
| `members.view` | Ver quién pertenece a la organización y con qué rol. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `members.manage` | Invitar miembros, cancelar sus invitaciones, cambiar su rol y quitarlos. | ✓ | ✓ |  |  |  |
| `ownership.manage` | Dar el rol de propietario, o cambiar o quitar a un miembro que es propietario. | ✓ |  |  |  |  |
| `accounts.view` | Ver el plan de cuentas y las monedas. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `accounts.manage` | Crear, cambiar de nombre, cerrar y reabrir las cuentas propias de la organización. | ✓ | ✓ |  |  | ✓ |
| `wallets.view` | Ver las billeteras y sus titulares. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `wallets.manage` | Crear, cerrar y reabrir billeteras. | ✓ | ✓ | ✓ |  | ✓ |
| `personal.data.view` | Ver completo el documento de identidad de una persona donde una respuesta debe llevarlo completo: el documento del comercio en el resumen de retenciones. En cualquier otro lugar, los documentos y los números de cuentas bancarias se enmascaran, sin importar quién pregunte (ADR 180). | ✓ | ✓ |  |  | ✓ |
| `entries.view` | Ver los asientos contables y los saldos que producen. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `entries.record` | Registrar asientos contables manuales y reversar asientos. | ✓ | ✓ |  |  | ✓ |
| `holds.view` | Ver las reservas: dinero apartado en una cuenta hasta que se captura, se libera o vence. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `holds.manage` | Crear reservas, capturarlas y liberarlas. | ✓ | ✓ |  |  | ✓ |
| `payments.view` | Ver los pagos entrantes, sus asientos y sus devoluciones. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `payments.return` | Devolver un pago entrante a su pagador por el riel. | ✓ | ✓ |  |  | ✓ |
| `payments.refund` | Reembolsar una parte o todo un pago entrante a su pagador por el riel. | ✓ | ✓ | ✓ |  | ✓ |
| `payouts.view` | Ver las dispersiones, sus lotes y archivos, y las cuentas bancarias a las que van las dispersiones de las billeteras. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `payouts.request` | Solicitar y cancelar dispersiones, y agregar y desactivar las cuentas bancarias a las que van las dispersiones de las billeteras. | ✓ | ✓ | ✓ |  | ✓ |
| `payout.batches.close` | Cerrar el lote de dispersiones de inmediato, antes del corte programado, y descargar los archivos de los lotes, que llevan los documentos de los titulares y los números de sus cuentas bancarias. | ✓ | ✓ |  |  | ✓ |
| `keys.view` | Ver las llaves de las billeteras. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `keys.manage` | Registrar y cancelar las llaves de las billeteras, y generar sus códigos QR. | ✓ | ✓ | ✓ |  | ✓ |
| `pricing.view` | Ver la comisión sobre los pagos entrantes, su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención, las excepciones de los comercios y sus resúmenes de retenciones. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `pricing.manage` | Cambiar la comisión, su IVA, las reglas de retención, el plazo de liberación, los datos del agente y las excepciones. | ✓ | ✓ |  |  | ✓ |
| `webhooks.view` | Ver los destinos del webhook, nunca sus secretos, y sus entregas con cada intento. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `webhooks.manage` | Crear, pausar, reanudar y desactivar destinos del webhook, rotar sus secretos y reenviar entregas. | ✓ | ✓ |  |  | ✓ |
| `events.view` | Ver la salud del sistema: lo que espera en la bandeja de salida, qué tan atrasado va cada consumidor, las proyecciones y los trabajos de fondo, como conteos y edades de todo el sistema, nunca los datos de otra organización (ADR 116). | ✓ | ✓ | ✓ | ✓ | ✓ |
| `reconciliation.view` | Ver la conciliación con el riel: los archivos de liquidación (y descargarlos: no llevan datos personales), su conciliación, las diferencias con su historial y el cuadre de la conciliación de la cuenta de compensación. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `reconciliation.resolve` | Proponer el asiento de ajuste de una diferencia, retirar la propuesta propia y leer ahora el buzón del riel. | ✓ | ✓ | ✓ |  | ✓ |
| `reconciliation.approve` | Aprobar o rechazar el ajuste que propuso otro miembro; aprobarlo registra su asiento. | ✓ | ✓ |  |  |  |
| `tokens.view` | Ver los tokens de API de la organización: sus nombres, alcances, estado y último uso, nunca sus secretos. | ✓ | ✓ |  |  |  |
| `tokens.manage` | Crear tokens de API, cuyo secreto se muestra una sola vez, y revocarlos. | ✓ | ✓ |  |  |  |
| `security.view` | Ver la bitácora de seguridad de la organización: los inicios de sesión y sus fallas, las esperas, los cierres de sesión, los cambios de contraseña y sus fallas, los tokens, las invitaciones, los roles, los miembros retirados y las decisiones sobre ajustes, con quién, cuándo y desde qué dirección (ADR 181, 205). | ✓ | ✓ |  |  |  |
| `reports.view` | Ver y descargar los reportes: el extracto de una cuenta o de una billetera, el balance de prueba y la liquidación de un comercio. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `seals.view` | Ver los sellos del libro mayor: lo que cubre cada uno, sus huellas y cuántos asientos esperan uno. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `seals.manage` | Sellar ahora los asientos que esperan un sello y verificar la cadena de sellos de la organización. | ✓ | ✓ |  |  | ✓ |
| `invariants.view` | Ver los resultados de las invariantes de la organización, con sus cifras, y el historial de sus fallas. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `invariants.evaluate` | Evaluar ahora las invariantes de la organización. | ✓ | ✓ |  |  | ✓ |
| `dashboard.view` | Ver el tablero: el saldo de la organización por función de sistema, su ecuación contable, el indicador de fondos de los clientes, su actividad y lo que pide atención (cada elemento solo para quien puede ver aquello de lo que trata). | ✓ | ✓ | ✓ | ✓ | ✓ |
<!-- /list -->

## La organización

Los datos de las organizaciones siempre se limitan a una sola organización: con una sesión, la del encabezado
`Organization-Id`, de la que la persona debe ser miembro; con un token, la del propio token. Una persona que no es
miembro de la organización recibe el mismo 404 que para una organización que no existe. `GET /api/v1/organization`
responde la organización activa con lo que quien llama puede hacer allí (`permissions`).

Sus propietarios y administradores leen su bitácora de seguridad en persona (un token nunca lo hace), primero lo más
reciente y por páginas: `GET /api/v1/organization/security-events`.
[Los controles y sus pruebas](../security/controls.md#la-bitácora-de-seguridad) dicen qué guarda la bitácora y que solo crece.

## Los datos de las personas

Los documentos de identidad y las cuentas bancarias salen enmascarados, sin importar quién pregunte, también en una
respuesta repetida: cuatro asteriscos y luego los últimos caracteres, como mucho cuatro y nunca más de la mitad del
valor (`****0123`). [Los datos de las personas](../security/data.md#quién-lo-ve) dice dónde sale completo un valor, y
con qué permiso (ADR 180).

## Montos, porcentajes y fechas

- Los montos son enteros JSON de la unidad menor de la moneda: centavos para COP (`150000` es COP 1.500,00) y centavos
  de dólar para USD. Nunca un decimal: `10.5` donde se espera un entero se rechaza. Llegan hasta 999.999.999.999.999.
- Los porcentajes son enteros JSON en milésimas de punto porcentual: `1200` es 1,2 %.
- Los instantes van en ISO 8601, en UTC; un parámetro de consulta recibe uno como `2026-11-26T05:00:00Z`. Un periodo es
  `[from, to)`: `from` incluido, `to` excluido. La hora de Colombia es UTC−5 (sin horario de verano), así que un día de
  Medellín empieza a las 05:00 UTC.

## Idempotencia

Un encabezado `Idempotency-Key` tiene de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones, tal cual
o como una cadena de Structured Field, y lo usual es un UUID aleatorio; el documento OpenAPI lo muestra en cada
operación que lo recibe. Las escrituras que registran movimientos de dinero lo exigen, salvo la cancelación de una
dispersión, que responde tal como está una dispersión ya cancelada. Enviar otra vez la misma solicitud con la misma
clave repite la primera respuesta, byte por byte pero sin un secreto que se muestra una sola vez, con
`Idempotent-Replayed: true`, y no ejecuta nada; la misma clave con otra solicitud es `422 idempotency-key-reused`. Las
claves se comparan dentro de la organización y para quien llama (el miembro o el token de API), y se respetan durante
24 horas.

```sh
CAFE_ACCOUNT=$(curl -s -H "Authorization: Bearer $TOKEN" "$API/wallets?q=Manila" | grep -o '"account":{"id":"[^"]*"' | sed -n 1p | cut -d'"' -f6)
KEY=guide-hold-$(date +%s)
for attempt in 1 2; do
  curl -s -D - -o /dev/null -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -H "Idempotency-Key: $KEY" \
    -d "{\"accountId\":\"$CAFE_ACCOUNT\",\"amount\":100,\"currency\":\"COP\",\"expiresIn\":60,\"description\":\"Guide example\"}" \
    "$API/holds" | grep -iE '^HTTP|^Location|^Idempotent-Replayed'
done
```

La segunda respuesta repite la primera (la misma `Location`) con `Idempotent-Replayed: true`: una reserva de COP 1,00,
que vence un minuto después.

## Paginación

Las listas largas se paginan por cursor, primero lo más reciente salvo que una operación diga otra cosa: `limit` fija el
tamaño de la página, de 1 a 200 (`400 invalid-parameter` si no), y una respuesta que tiene más lleva `nextCursor`, que
se devuelve como `cursor` para la página siguiente; la última página no lo lleva. Un extracto se pagina igual, primero
el movimiento más antiguo. Los sellos se paginan por número, con `nextBefore` devuelto como `before`.

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payments?limit=2" | grep -o '"nextCursor":[^,}]*'
```

## Errores

Cada error es un problema RFC 9457: [problems.md](problems.md) dice qué lleva y según qué decide un programa cliente, y
lista cada tipo. El `title` y el `detail` de un problema están en inglés llano, para desarrolladores.

Una solicitud se verifica en un solo orden, con una sesión igual que con un token: sin credencial, 401; sin ser miembro
de la organización (o con un token de otra), 404; sin el permiso que declara la operación (su `x-permission` en el
documento OpenAPI), 403, antes de leer nada del contenido de la solicitud, así que a quien no puede llamar la operación
no se le responde 400 por un cuerpo que no es válido; solo entonces el contenido, 400 cuando no es válido. El servicio
verifica otra vez el permiso, junto con lo que algunas solicitudes piden además.

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/trial-balance?currency=COP"   # invalid-parameter: it needs from
```

## Reportes

Tres reportes, en JSON para leer y en CSV para descargar (`.csv` después del nombre del reporte). Son informes
gerenciales de este producto, hechos con su plan de cuentas de ejemplo: no son estados financieros, ni certificados, ni
reportes para ninguna autoridad. Un reporte cubre como mucho 366 días, y una respuesta, como mucho 100.000 filas;
pasado cualquiera de los dos límites, se rechaza con un problema que nombra el límite. Un CSV sale como un adjunto con
el nombre que le da el servicio; en él, un texto que empieza por `=`, `+`, `-`, `@`, un tabulador o un retorno de carro
empieza con un apóstrofo, para que una hoja de cálculo lo conserve como texto en vez de ejecutarlo como una fórmula
(ADR 166). Los montos se escriben como números, sin tocarlos.

- `GET /api/v1/reports/statement?accountId=…` (o `walletId=…`) `&from=…&to=…`: el extracto de una cuenta, a partir de
  la proyección de movimientos. Dice si está completo: solo cuando el periodo terminó y la proyección tiene cada una de
  sus líneas, y el CSV de un periodo completo da los mismos bytes cada vez.
- `GET /api/v1/reports/trial-balance?currency=COP&from=…&to=…`: el balance de prueba, del libro mayor, leído en una sola
  instantánea, con sus tres igualdades y sus cifras.
- `GET /api/v1/reports/merchant-settlement?walletId=…&from=…&to=…`: la liquidación de un comercio, atada al libro mayor:
  su saldo inicial, más lo que suma, menos lo que resta, es su saldo final, el saldo de la billetera en el libro mayor al
  final del periodo.

El resumen de retenciones de un comercio para un año es un reporte aparte, con el permiso `pricing.view`:
`GET /api/v1/reports/withholding-summary?walletId=…&year=2026`. Reúne lo que necesita un certificado; no es uno.

```sh
FROM=$(date -u -d "$(date +%Y-%m-01) 05:00" +%Y-%m-%dT%H:%M:%SZ)
FLORES=$(curl -s -H "Authorization: Bearer $TOKEN" "$API/wallets?q=Flores" | grep -o '"items":\[{"id":"[^"]*"' | cut -d'"' -f6)
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/trial-balance?currency=COP&from=$FROM" | grep -o '"checks":.*'
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/merchant-settlement?walletId=$FLORES&from=$FROM" | grep -o '"checks":\[[^]]*\]'
curl -s -H "Authorization: Bearer $TOKEN" -o statement.csv "$API/reports/statement.csv?walletId=$FLORES&from=$FROM"
```

## El libro mayor sellado

[El pasado sellado](../product.md#el-pasado-sellado) dice qué es un sello, qué muestra y qué no. `GET /api/v1/seals`
lista los sellos, `GET /api/v1/seals/{number}` da uno con los identificadores de sus asientos, en orden, y
`GET /api/v1/seals/status` dice cuántos asientos esperan uno y desde cuándo (`seals.view`); los propietarios y los
administradores (y los tokens con `seals.manage`) sellan ahora con `POST /api/v1/seals` y verifican la cadena con
`GET /api/v1/seals/verification`.

## Los asientos y el recorrido de una operación

`GET /api/v1/entries` lista los asientos, primero el más reciente, filtrados por `accountId`, `kind`, `from` y `to`, por
la operación de la que viene un asiento (`originType` y `originId`, como `payout` y su identificador) y por quién lo
registró (`recordedByKind`: `person`, `token` o `system`; `recordedBy`: un actor). Cada asiento dice el sello que lo
contiene (`sealNumber`). Un asiento leído solo (`GET /api/v1/entries/{entryId}`) también viene como cuentas T
(`tAccounts`: una por cuenta, con sus débitos y créditos, sus totales, la naturaleza de la cuenta y lo que el asiento le
hace) con la comprobación de débitos y créditos por moneda.

`GET /api/v1/entries/trail?origin=type:id&origin=type:id` da el recorrido de una operación: cada asiento de esos
orígenes, en el orden en que se registraron, cada uno con sus cuentas T, y el efecto neto de todos ellos en cada cuenta.
El recorrido de un pago nombra el pago (`incoming_payment:…`), su devolución (`payment_return:…` y `hold:` de la reserva
de la devolución) y las reservas de sus reembolsos (`hold:…`); el de una dispersión, la dispersión (`payout:…`); el de
una reserva, la reserva; el de un ajuste de la conciliación, el ajuste (`reconciliation_resolution:…`). Ese tipo de
origen conserva un nombre anterior del ajuste porque los asientos sellados lo llevan. El panel los dibuja como cuentas
T; cada cifra es un entero de la API.

```sh
PAYOUT=$(curl -s -H "Authorization: Bearer $TOKEN" "$API/payouts?limit=1" | grep -o '"id":"[^"]*"' | sed -n 1p | cut -d'"' -f4)
curl -s -H "Authorization: Bearer $TOKEN" "$API/entries/trail?origin=payout:$PAYOUT" | grep -o '"netEffect":.*'
```

## El tablero

Tres lecturas, con el permiso `dashboard.view`, hechas para la primera página del panel y útiles para un área de
operaciones:

- `GET /api/v1/balance`: el saldo de la organización por función de sistema de su plan, del libro mayor en una sola
  instantánea, moneda por moneda (COP y USD nunca se suman entre sí): la posición (el dinero en el riel y en el banco, lo
  que se les debe a las billeteras de los clientes y de los comercios, con lo reservado y lo disponible, las dispersiones
  en tránsito, los impuestos y las retenciones por pagar, lo que está por devolver, los fondos por identificar, el
  patrimonio, los ingresos y los gastos), la ecuación contable con sus cifras (los activos son iguales a los pasivos más
  el patrimonio más los ingresos menos los gastos, con los saldos que el balance de prueba lee hasta ahora) y el
  indicador de fondos de los clientes (lo que se les debe a los clientes frente al dinero en el riel y en el banco: un
  indicador de este producto, no una regla de ninguna autoridad). Una vista gerencial hecha con el plan de ejemplo, no
  un estado financiero.
- `GET /api/v1/movements/activity`: hoy, los últimos siete y los últimos treinta días, a partir de la proyección de
  movimientos, en la zona horaria de los cortes del producto (`timeZone`), con una serie por hora y por día, y qué tan
  atrasada va la proyección. Cada cifra tiene `count` y `amount`: los pagos recibidos cuentan lo que trajo el riel (en
  bruto); `fees` son las comisiones que se cobraron en el periodo, y `feesUndone`, lo que las devoluciones deshicieron
  de ellas. El resultado de un periodo es ingresos menos gastos del plan de ejemplo: una cifra gerencial, no tributaria.
- `GET /api/v1/attention`: lo que pide atención, cada elemento solo para quien puede ver aquello de lo que trata.

El saldo viene del libro mayor, y la actividad, de la proyección, así que los dos pueden reflejar momentos distintos.
Cada solicitud lee de nuevo: ninguna de las tres se guarda en caché.

## Las invariantes y la salud del sistema

Las invariantes son comprobaciones que el producto hace sobre sus propios datos: [docs/invariants.md](../invariants.md)
describe cada regla y [cómo leer su resultado](../invariants.md#cómo-leer-un-resultado) (`holds`, `fails` o `not_evaluable`).
`GET /api/v1/invariants` (`invariants.view`) da el último resultado de cada regla y el historial de fallas;
`POST /api/v1/invariants/evaluations` (`invariants.evaluate`, propietarios y administradores) evalúa ahora y responde
200 con los resultados, o 202 cuando tarda más que la espera o hay otra evaluación en curso.

`GET /api/v1/health` (`events.view`) dice cómo va todo el sistema: la bandeja de salida, cada consumidor, cada
proyección y cada trabajo de fondo, cada uno con cuándo se midió y un estado (`ok`, `attention` o `bad`) según umbrales
que son límites de operación de la pila local. Esas cifras son conteos y edades sobre todas las organizaciones, nunca los
datos de una organización; las invariantes que están a su lado son las de la organización activa.

## Webhooks

Los eventos de los pagos, las devoluciones, los reembolsos, las dispersiones y la conciliación se pueden entregar a una
dirección de la organización, firmados con un secreto de ese destino, al menos una vez y sin un orden particular: un
receptor es idempotente según el `id` del evento. [webhooks.md](../events/webhooks.md) cuenta cómo verificar una
entrega, y `GET /api/v1/webhooks/event-types` lista los tipos que puede recibir un destino.

## Qué cambia dentro de /api/v1

Dentro de `/api/v1`, `make test-contracts` falla ante un cambio incompatible del documento OpenAPI que
[declared-changes.md](declared-changes.md) no declare (ADR 142). Un cambio compatible puede ocurrir en cualquier
momento: una operación nueva, un parámetro o un campo de solicitud nuevo y opcional, un campo nuevo en una respuesta, un
tipo de problema nuevo, un encabezado nuevo en una respuesta. Los programas cliente ignoran los campos que no conocen y
tratan como fallas los tipos de problema que no conocen. Un cambio incompatible es uno que notaría un programa cliente
existente: quitar o cambiar el nombre de una operación, un campo, un parámetro o un valor; cambiar el tipo, el
significado o la unidad de un campo; volver obligatorio algo opcional; cambiar lo que significa un código de estado o
un tipo de problema; o restringir lo que puede hacer un token o un rol sin un permiso nuevo. Un cambio así se declara en
[declared-changes.md](declared-changes.md), con su fecha y su motivo, antes de la primera versión publicada o con una
versión nueva de la API. Los eventos siguen sus propias reglas, en
[docs/events](../events/README.md#versiones-y-compatibilidad).
Los nombres cambiaron una vez, para seguir un solo vocabulario, como consta en el
[ADR 114](../adr/0114-the-names-of-the-api.md).

Limpia al terminar: revoca el token que creaste (en el panel, Tokens, o con
`POST /api/v1/organization/tokens/{tokenId}/revoke` con la sesión) y borra los archivos `jar` y `statement.csv`.
