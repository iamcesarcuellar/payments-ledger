# Lo que hace el producto

[English](../product.md) <!-- source: sha256 12a46aa73fb3c475 -->

Todo lo que funciona hoy, área por área, para quien quiera saber qué hace el producto; cada área nombra el documento o
la decisión que dice más. El riel, el banco y los datos son [simulados](simulators.md); lo que el producto no hace está
en su [hoja de ruta](roadmap.md).

- [Organizaciones, cuentas y billeteras](#organizaciones-cuentas-y-billeteras)
- [Asientos, saldos y reservas](#asientos-saldos-y-reservas)
- [Pagos que entran](#pagos-que-entran)
- [Comisiones e impuestos](#comisiones-e-impuestos)
- [Dispersiones a cuentas bancarias](#dispersiones-a-cuentas-bancarias)
- [La conciliación diaria](#la-conciliación-diaria)
- [Eventos](#eventos) y [webhooks](#webhooks)
- [La API y sus tokens](#la-api-y-sus-tokens)
- [Reportes](#reportes)
- [El pasado sellado](#el-pasado-sellado)
- [Las reglas que el producto comprueba sobre sí mismo](#las-reglas-que-el-producto-comprueba-sobre-sí-mismo)
- [El panel](panel.md), pantalla por pantalla

## Organizaciones, cuentas y billeteras

Las personas inician sesión y pertenecen a organizaciones, con un rol en cada una; entran a una por invitación. Cada
organización tiene su plan de cuentas, en COP y USD: un plan de cuentas inicial propio del producto, no el PUC de
Colombia ni ningún catálogo oficial. Las billeteras de los clientes y de los comercios son cuentas del libro mayor; el
documento de identidad de un titular es opcional ([ADR 14](adr/0014-chart-of-accounts-model.md),
[ADR 15](adr/0015-wallets-are-ledger-accounts.md), [ADR 40](adr/0040-payment-keys-and-holder-documents.md)).

## Asientos, saldos y reservas

Cada movimiento de dinero es un asiento contable cuyos débitos son iguales a sus créditos, en cada moneda. Un asiento
nunca se cambia ni se borra: lo que estaba mal lo deshace su reversión, otro asiento enlazado con él
([ADR 21](adr/0021-journal-entry-model.md)). Los asientos también se pueden registrar a mano; un asiento manual, o la
captura de una reserva creada a mano, se puede reversar a mano
([ADR 57](adr/0057-operations-resolve-their-own-holds-and-entries.md)).

Una reserva aparta dinero hasta que se captura (todo o una parte, una sola vez), se libera o vence. Lo disponible es el
saldo menos lo reservado, y la base de datos impide que quede por debajo de cero en cada cuenta que tiene esa regla:
toda billetera la tiene. Las cuentas de sistema de cada plan, como la cuenta de compensación del riel, están en casi
todas las operaciones y no la tienen ([ADR 22](adr/0022-balances-and-hot-accounts.md)).

Las escrituras son idempotentes gracias al encabezado `Idempotency-Key`: una escritura que se pide otra vez con la misma
clave en las 24 horas siguientes tiene un solo efecto y una sola respuesta.

## Pagos que entran

Llegan por el [riel simulado de pagos inmediatos](simulators.md#el-riel-simulado-de-pagos-inmediatos). Las billeteras
admiten llaves y códigos QR. El libro mayor acepta o rechaza cada orden en segundos, acredita la billetera solo cuando
el riel confirma que la orden se liquidó ([ADR 35](adr/0035-accept-then-credit-on-settlement.md)), y devuelve un pago
cuando se le pide. Cada mensaje del riel tiene un solo efecto, sin importar cuántas veces llegue.

Un pago también se puede reembolsar por partes, por el riel, hasta su monto. El reembolso sale de lo disponible en la
billetera y deja los cargos como estaban, lo cual es una decisión del producto
([ADR 65](adr/0065-refunds-are-partial-returns-that-keep-the-charges.md)).

## Comisiones e impuestos

Sobre los pagos que reciben, los comercios pagan lo que fija su organización: una comisión (que puede ser distinta para
un comercio), el IVA sobre la comisión y las retenciones en la fuente que la organización decida aplicar. Cada
porcentaje se puede configurar y tiene versiones ([ADR 49](adr/0049-prices-are-versions-in-force-from-an-instant.md)),
y cada cargo queda escrito para siempre con su pago y su asiento ([ADR 50](adr/0050-charges-written-for-good.md)). Una
devolución le da al pagador el monto completo, y deshace los cargos.

Un plazo de liberación puede mantener aparte el dinero de un comercio hasta su fecha. Un comercio con documento de
identidad tiene un resumen de sus retenciones por año, una vez que su organización ha dado sus datos como agente de
retención; no es un certificado, porque no lleva firma.

Los datos de demostración usan porcentajes de ejemplo: qué impuestos y qué retenciones se aplican es una decisión
tributaria propia de cada organización.

## Dispersiones a cuentas bancarias

Las billeteras en COP envían dinero a cuentas bancarias. Una dispersión sale de la billetera cuando se solicita y viaja
en un lote, cuyo archivo se genera una sola vez y se guarda con su SHA-256. El
[banco simulado](simulators.md#el-banco-simulado) la paga, la rechaza con su motivo o la devuelve después de pagarla;
cada respuesta se aplica una sola vez, sin importar cuántas veces llegue.

Los lotes se cierran en un corte (de forma predeterminada, de lunes a viernes a las 15:00, hora de Colombia) o a mano.
El corte, los límites de una dispersión y la longitud de un número de cuenta son reglas de este producto.

## La conciliación diaria

Cada vez que el riel simulado cierra su día, el libro mayor toma de su buzón el archivo de liquidación de cada
organización y empareja cada una de sus líneas con las líneas de la cuenta de compensación del riel (1100), por la
referencia del riel. Cada diferencia recibe uno de cinco tipos. Una que fue una demora, o cuya línea se reversa, se
cierra sola; cualquier otra se cierra con un asiento de ajuste que un miembro propone y otro aprueba, nunca quien lo
propuso ni quien creó el token de API que lo propuso. Un cuadre de la conciliación explica cada peso de la 1100, y lo
que deja sin explicar debe ser cero. El resto está en [Conciliación](reconciliation.md).

## Eventos

Cada hecho sale como un evento, que se escribe en una bandeja de salida en la misma transacción que el hecho. Un
publicador lo publica en Apache Kafka; mientras Kafka está caído, la API sigue moviendo dinero y los eventos esperan en
la bandeja de salida. Los eventos se entregan al menos una vez, y cada consumidor lleva una bandeja de entrada, así que
cada evento tiene un solo efecto en cada consumidor. El orden se mantiene por clave dentro de un tópico, allí donde un
bloqueo pone en orden las transacciones; en la mayoría de los eventos, la clave es la cuenta.

Tres consumidores los leen: uno mantiene la proyección de movimientos, que la API lee con el saldo después de cada
movimiento y el resumen de un periodo, y que una reconstrucción por relectura vuelve a construir con la misma huella;
otro mantiene las líneas de la cuenta de compensación del riel de cada organización, para la conciliación; y otro crea
las entregas de los webhooks. [El catálogo de eventos](events/README.md) tiene cada tipo, su clave, su orden caso por
caso y su cuerpo.

## Webhooks

Les avisan a los sistemas propios de una organización sobre los pagos, las devoluciones, los reembolsos, las
dispersiones y la conciliación. Cada entrega se firma con el secreto de su destino y, cuando falla, se intenta otra vez
con esperas cada vez más largas; una puede llegar más de una vez, y sin un orden particular.
[Webhooks](events/webhooks.md) dice adónde puede apuntar un destino, cómo se intentan sus entregas, cómo se guarda su
secreto y cómo un receptor verifica una entrega.

## La API y sus tokens

Los sistemas usan la misma API que el panel, con tokens de API de su organización: credenciales de portador con
alcances, propias de este producto, que un propietario o un administrador crea en persona y que nunca hacen más de lo
que puede su creador. Las solicitudes se cuentan por sesión, por token y por dirección y, pasado su límite, la API
responde `429` con los segundos que hay que esperar
([ADR 161](adr/0161-requests-are-counted-per-credential-and-per-address.md)).
[La guía de la API](api/README.md) la repasa con ejemplos.

## Reportes

Tres, en JSON y CSV: el **extracto** de una cuenta o de una billetera, el **balance de prueba** y la
**liquidación del comercio**, además del resumen de retenciones de un comercio;
[la guía de la API](api/README.md#reportes) dice qué tiene cada uno. Son informes gerenciales hechos con el plan de
cuentas de ejemplo del producto, no estados financieros, certificados ni reportes para ninguna autoridad.

## El pasado sellado

El libro mayor está sellado: cada asiento termina en un sello de su organización, y solo en uno. Cada sello guarda el
SHA-256 de sus asientos y una huella encadenada a la anterior, y también sale como un evento de `ledger.seals.v1`, un
tópico que nunca vence, para que la última huella quede guardada también fuera de la base de datos.

Sellar deja evidencia de las alteraciones: muestra después que un asiento sellado no cambió. No impide cambiarlo, no es
una firma digital, no lleva la marca de tiempo de un tercero ni ningún ancla externa, y no detecta a quien controle la
base de datos, reescriba toda la cadena y no se enfrente a una copia de la última huella
([ADR 109](adr/0109-what-the-verification-detects.md)).

## Las reglas que el producto comprueba sobre sí mismo

El producto comprueba nueve invariantes sobre sus propios datos, como que cada asiento cuadre. Detectan una
inconsistencia: no la evitan, lo que sí hacen las restricciones de la base de datos y la forma en que escribe el libro
mayor, y no la reparan. [Invariantes](invariants.md) tiene cada regla, cómo leer su resultado y cómo se evalúa.
