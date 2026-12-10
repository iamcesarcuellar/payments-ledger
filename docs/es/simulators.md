# Lo que se simula

[English](../simulators.md) <!-- source: sha256 c282a7b9342a5ee7 -->

Lo que hace las veces del mundo exterior, para quien corre el producto o sopesa lo que afirma. El riel de pagos
inmediatos, el banco y el receptor de prueba de webhooks de la pila local son simuladores que viven en este
repositorio. Cada organización, persona, documento, llave y monto es sintético. Nada se conecta con ningún banco, riel
de pagos ni institución, y nada ha corrido en producción.

Los números de cédula de ciudadanía de ejemplo de la demostración y de las guías tienen diez dígitos y empiezan por
999, por encima de los números expedidos a personas hasta ahora. Los números de celular de ejemplo empiezan por 399,
el prefijo que el plan de numeración de Colombia destina a pruebas. Eso hace que una coincidencia con una persona real
sea improbable, no imposible ([ADR 151](adr/0151-example-documents-and-mobiles-in-ranges-set-apart.md)).

Los mensajes del riel, sus archivos de liquidación y los archivos bancarios toman la estructura de ISO 20022. Ningún
archivo de esquema oficial hace parte del repositorio: se validan contra los esquemas oficiales solo cuando una persona
descarga esos esquemas ([pruebas](testing.md#los-esquemas-oficiales-de-iso-20022),
[ADR 153](adr/0153-the-official-iso-20022-schemas-are-checked-by-hand.md)).

## El riel simulado de pagos inmediatos

El riel toma como modelo la arquitectura pública de Bre-B, el sistema de pagos inmediatos interoperable del Banco de
la República, en operación desde el 6 de octubre de 2025: un directorio centralizado de llaves (DICE) y un mecanismo
operativo de liquidación (MOL), que liquida cada orden en bruto y en tiempo real con dinero del banco central. Como
Bre-B, maneja cinco tipos de llave (el número del documento de identidad, el número de celular, el correo electrónico,
un identificador alfanumérico que empieza por @ y el código del establecimiento de un comercio), le muestra al pagador
el nombre enmascarado del beneficiario antes de confirmar, le da a una transferencia 20 segundos como máximo y la
limita a 1.000 UVB, COP 12.110.000 en 2026 (la UVB de 2026 es de COP 12.110, según la Resolución 3488 de 2025 del
Ministerio de Hacienda y Crédito Público). Fuentes: banrep.gov.co, sus preguntas frecuentes sobre Bre-B y el documento
técnico «Bre-B: Sistema de Pagos Inmediatos Interoperado de Colombia» (febrero de 2026).

Es un simulador de este repositorio y nada más: no implementa los anexos técnicos de Bre-B, no se conecta con nada real
y no usa el distintivo de Bre-B.

- **Sus mensajes** toman la estructura de ISO 20022 (pacs.008, pacs.002, pacs.004 y pacs.028) en versiones que eligió
  el simulador; nada aquí afirma que Bre-B use esos mensajes ni esas versiones.
- **Sus códigos QR** toman la estructura de EMV QRCPS en el modo presentado por el comercio (EMV® es una marca
  registrada en EE. UU. y en otros países, y una marca no registrada en los demás. La marca EMV es propiedad de
  EMVCo, LLC.) con un identificador propio del simulador: ninguna aplicación de pago real puede pagarlos
  ([ADR 41](adr/0041-qr-codes.md)). Donde el panel muestra uno, dice que es solo para el riel simulado.
- **Su propia API** no tiene autenticación: es una herramienta para la pila local, el clúster local y las
  demostraciones.

Consulta el [ADR 34](adr/0034-the-simulated-rail.md).

### Su día de liquidación

El riel simulado tiene una fecha de liquidación propia, que avanza un día calendario cada vez que el día se cierra a
mano, desde el panel o desde su API, y nunca retrocede. Cada cierre le deja un archivo de liquidación a cada
organización inscrita en él, y el simulador puede poner diferencias a propósito en el próximo archivo de una
organización. El archivo es propio de este simulador: no viene de ningún sistema real y cada uno de sus datos es
sintético. [Conciliación](reconciliation.md#el-día-de-liquidación-y-su-archivo) describe el día, el archivo y
[las diferencias puestas a propósito](reconciliation.md#diferencias-puestas-a-propósito). Consulta el
[ADR 88](adr/0088-the-rail-settlement-day-and-its-file.md) y el
[ADR 97](adr/0097-differences-the-simulator-puts-on-purpose.md).

## El banco simulado

El banco que paga las dispersiones es, como el riel, un simulador de este repositorio, dentro del mismo servicio del
simulador: no se conecta con ningún banco ni con ninguna cámara de compensación, y cada uno de sus datos es sintético.
Sus bancos de destino son ficticios, como lo dicen sus nombres: 9001 Banco Simulado Uno, 9002 Banco Simulado Dos y
9003 Cooperativa Simulada Tres.

Un riel por lotes responde más tarde que uno inmediato: el banco simulado responde cada lote cuando se cierra su día
hábil, a mano desde el panel o desde su propia API. Su fecha del día hábil siempre es un día entre semana y pasa al
siguiente en cada cierre, nunca hacia atrás; no modela festivos. Sus decisiones dependen solo de los datos, así que
cada resultado se puede obtener a propósito:

- un banco de destino fuera de su directorio, o un número de cuenta que termina en 0001, 0004 o 0006, se rechaza;
- la cuenta de una organización en el banco sin saldo suficiente rechaza lo que no alcanza a cubrir;
- una cuenta que termina en 0090 se paga, y se devuelve en el cierre siguiente.

Sus fallas simuladas retrasan un reporte un cierre, lo publican dos veces, lo publican solo cuando se pide o devuelven
lo que se pagó.

Sus archivos toman la estructura de ISO 20022: el lote es un pain.001.001.09 (CustomerCreditTransferInitiation), el
reporte de estado, un pain.002.001.10 (CustomerPaymentStatusReport), y la devolución de una dispersión ya pagada, un
camt.054.001.08 (BankToCustomerDebitCreditNotification). Los escribe y los lee el propio código de este repositorio,
a partir de las definiciones públicas. Los motivos de un rechazo o de una devolución son códigos externos de ISO 20022,
con el significado que ISO les da, y [los eventos de las dispersiones](events/README.md#dispersiones) los listan; en los
reportes, ACSC es pagada y RJCT es rechazada.

Como la del riel, su propia API no tiene autenticación. Consulta el [ADR 63](adr/0063-the-simulated-bank-day.md) y el
[ADR 67](adr/0067-the-simulated-bank.md).

## Su propia API

El servicio del simulador responde cuatro clases de rutas (`http://127.0.0.1:8702` en la pila local): bajo `/api/v1`, sin
autenticación, la sección Simulador del panel y a quien maneja a mano el riel y el banco; bajo `/rail/v1` y `/bank/v1`,
las llamadas del libro mayor al riel y al banco, cada una con su firma; y bajo `/webhooks`, los receptores de prueba que
reciben los webhooks del libro mayor. Ninguna hace parte de la API del producto, y no tienen documento OpenAPI: esta lista
se lee de su código, y `make lint` falla cuando no es lo que el código mapea hoy
([ADR 290](adr/0290-the-catalogue-of-errors-and-the-simulators-routes-come-from-the-code.md)).

<!-- list: simulator-api -->
| Operación | Qué hace |
| --- | --- |
| `GET /api/v1/bank` | La fecha hábil del banco y su último cierre |
| `GET /api/v1/bank/accounts` | Las cuentas de los clientes del banco, las organizaciones del libro mayor |
| `GET /api/v1/bank/accounts/{participantId}` | La cuenta de un cliente; un participante que aún no tiene una recibe 404 hasta su primer depósito o su primer lote |
| `GET /api/v1/bank/banks` | Los bancos de destino a los que paga el banco, fijos y ficticios |
| `GET /api/v1/bank/batches` | Los lotes que recibió el banco, de un participante o de todos |
| `GET /api/v1/bank/batches/{batchId}` | Un lote, con sus transacciones tal como el banco las decidió |
| `GET /api/v1/bank/day-closes` | Los cierres del día hábil del banco, como mucho `limit` (20 si no lo dice) |
| `POST /api/v1/bank/day-closes` | Cierra el día hábil: decide los lotes del día, devuelve lo que toca, publica los archivos y mueve la fecha |
| `GET /api/v1/bank/deposits` | Los depósitos en las cuentas de los clientes, de un participante o de todos |
| `POST /api/v1/bank/deposits` | Deposita en la cuenta de un participante y la abre la primera vez: 201 con el depósito; la misma referencia y el mismo monto otra vez responden 200 con el mismo depósito, y otro monto, 409 |
| `GET /api/v1/bank/faults` | Las fallas del banco, cada una con su modo |
| `PUT /api/v1/bank/faults/{kind}` | Cambia una falla del banco: apagada, para el próximo lote (`next`) o hasta que se apague (`on`) |
| `GET /api/v1/bank/files` | Cada archivo que el banco recibió y publicó, del más reciente al más antiguo, de un participante o de todos |
| `GET /api/v1/bank/files/{fileId}/content` | Los bytes de un archivo publicado, los mismos de cuando se escribió; un archivo de lote que recibió el banco lleva documentos y cuentas de titulares, y se responde como si esta consola no lo tuviera |
| `GET /api/v1/directory` | El directorio de llaves del riel, de la más reciente a la más antigua, con el nombre de cada titular enmascarado como lo ve quien paga |
| `GET /api/v1/directory/resolve` | Lo que ve quien paga de una llave (`type` y `value`) antes de confirmar: el participante, la cuenta y el nombre enmascarado del titular |
| `GET /api/v1/faults` | Las fallas del riel, cada una con su modo |
| `PUT /api/v1/faults/{kind}` | Cambia una falla del riel: apagada, para la próxima operación (`next`) o hasta que se apague (`on`), con sus segundos o sus copias |
| `GET /api/v1/participants` | Los participantes del riel: las organizaciones del libro mayor que inscribió, y el participante externo que les paga |
| `POST /api/v1/participants` | Inscribe una organización del libro mayor una sola vez, con su llave de firma: la misma referencia con la misma llave responde 200 con el participante, y con otra llave se rechaza; la llave nunca se vuelve a mostrar |
| `GET /api/v1/positions` | Los totales liquidados de cada participante; su posición neta es lo que recibió menos lo que envió |
| `POST /api/v1/qr-codes/read` | Lee el contenido de un código QR y, cuando nombra una llave activa, la resuelve |
| `GET /api/v1/returns` | Las devoluciones del riel, como mucho `limit` (50 si no lo dice) |
| `GET /api/v1/settlement` | La fecha de liquidación, cuántos días se cerraron y el último cierre |
| `GET /api/v1/settlement/day-closes` | Los cierres del día de liquidación, como mucho `limit` (20 si no lo dice) |
| `POST /api/v1/settlement/day-closes` | Cierra el día de liquidación: escribe el archivo de la fecha de cada participante, lo publica y mueve la fecha |
| `GET /api/v1/settlement/differences` | Las diferencias puestas en los archivos de un participante, de un archivo o de todos, del archivo más reciente al más antiguo |
| `GET /api/v1/settlement/faults` | Las fallas del buzón, cada una con su modo |
| `PUT /api/v1/settlement/faults/{kind}` | Cambia una falla del buzón: apagada, para el próximo cierre (`next`) o hasta que se apague (`on`) |
| `GET /api/v1/settlement/files` | Los archivos de liquidación de un participante, o de todos, del más reciente al más antiguo |
| `GET /api/v1/settlement/files/{fileId}` | Un archivo de liquidación, con sus líneas y las diferencias puestas en él |
| `GET /api/v1/settlement/files/{fileId}/content` | Los bytes de un archivo de liquidación, los mismos de cuando se escribió |
| `GET /api/v1/settlement/positions` | La posición de cada participante del libro mayor en el riel y en su último archivo, o la de uno (`participantId`) |
| `GET /api/v1/settlement/requests` | Lo que se pide para el próximo archivo de cada participante |
| `PUT /api/v1/settlement/requests/{participantId}` | Pide para el próximo archivo del participante tantas líneas de cada clase de diferencia (de 0 a 50 cada una), que toma el cierre que arma el archivo; todo en cero retira el pedido |
| `GET /api/v1/transfers` | Las transferencias del riel, de la más reciente a la más antigua; `before` es el `acceptedAt` de la última transferencia de la página anterior |
| `POST /api/v1/transfers` | Envía un pago desde el participante externo; el riel responde de inmediato con la transferencia, rechazada o pendiente mientras la entrega |
| `GET /api/v1/transfers/{transferId}` | Una transferencia, como está |
| `GET /api/v1/webhook-receivers` | Los receptores de prueba de webhooks, cada uno con su dirección, si tiene secreto, sus fallas y cuántas entregas recibió |
| `PUT /api/v1/webhook-receivers/{name}` | Crea el receptor con este secreto, o reemplaza su secreto |
| `PUT /api/v1/webhook-receivers/{name}/faults` | Define las fallas del receptor: responder 500 a las próximas `failNext` entregas, y esperar `slowSeconds` antes de responder las próximas `slowNext` |
| `GET /api/v1/webhook-receivers/received` | Lo que recibieron los receptores, de lo más reciente a lo más antiguo, de un receptor o de todos |
| `GET /bank/v1/banks` | Los bancos a los que paga el banco simulado, fijos y ficticios, para el libro mayor |
| `POST /bank/v1/batch-status` | Cómo va uno de los lotes del cliente, por su identificador de mensaje: recibido, o procesado con su reporte publicado o todavía no; un reporte que el banco retuvo se publica ahora, y un lote que nunca recibió se responde con 404 |
| `POST /bank/v1/files` | Recibe un archivo de lote: 201 la primera vez, 200 con el mismo recibo para el mismo mensaje y los mismos bytes, 409 `bank-file-conflict` para el mismo mensaje con otros bytes, 400 `bank-file-invalid` para un archivo que el banco no puede leer |
| `POST /bank/v1/outbox` | La bandeja de salida del cliente después del cursor `after` (0 desde el principio), del más antiguo al más reciente, como mucho `limit` archivos |
| `GET /bank/v1/outbox/{fileId}` | Un archivo publicado de la bandeja de salida del cliente, sus bytes; 404 cuando no es uno de ellos |
| `POST /rail/v1/keys` | Registra una llave para una de las cuentas del participante: 201 la primera vez, 200 las siguientes, 409 cuando otra cuenta la tiene |
| `POST /rail/v1/keys/cancellations` | Saca del directorio una de las llaves del participante; una llave que no está se responde como ausente |
| `POST /rail/v1/returns` | Devuelve una transferencia liquidada que recibió el participante, decidida de inmediato y respondida con un pacs.002: ACSC cuando se liquida, RJCT con su motivo si no; aquí actúan las fallas de una devolución |
| `GET /rail/v1/statements/{fileId}` | Uno de los archivos de liquidación del participante, sus bytes, los mismos cada vez; 404 cuando no es uno de sus archivos |
| `POST /rail/v1/statements/mailbox` | El buzón de archivos de liquidación del participante después del cursor `after` (0 desde el principio), del más antiguo al más reciente, como mucho `limit` |
| `POST /rail/v1/status-requests` | Cómo va una de las operaciones del participante, como un pacs.002; 404 cuando el riel no tiene esa operación suya |
| `POST /webhooks/{name}` | Recibe un webhook que el libro mayor entrega a un receptor de prueba, al que solo se llega desde dentro de la pila; su respuesta depende de la firma y de las fallas del receptor |
<!-- /list -->
