# Lo que se simula

[English](../simulators.md) <!-- source: sha256 9b79550ef457db18 -->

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
