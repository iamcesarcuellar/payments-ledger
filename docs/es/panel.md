# Un paseo por el panel

[English](../panel.md) <!-- source: sha256 3c6fcd2ecbfac7f5 -->

Lo que muestra cada pantalla del panel, para quien lo abre por primera vez. Con la [pila local](local-stack.md) en
marcha y sus datos de demostración, el panel está en <http://127.0.0.1:8701>. Las imágenes son de esos datos: todos
son sintéticos.

![El tablero del panel, con su menú a la izquierda. Lo que pide atención: tres diferencias de conciliación abiertas, y un ajuste que espera su aprobación. Luego los saldos en pesos, del libro mayor: el dinero en el riel y en el banco, lo que se les debe a las billeteras, los impuestos por pagar, el patrimonio y los ingresos.](../captures/es/dashboard.webp)

*El tablero: lo que pide atención, y dónde está el dinero.*

El menú tiene sus grupos en este orden, y a cada persona le muestra solo lo que su rol le permite ver.

- **Resumen.** El tablero, más abajo.
- **Libro mayor.** Cuentas (el plan de cuentas, con el saldo de cada cuenta auxiliar y los totales de cada cuenta
  agrupadora; las cuentas de las billeteras están en Billeteras), Billeteras (el saldo, lo reservado y lo
  disponible de cada cliente y de cada comercio, con sus llaves, sus dispersiones, su extracto y, para los
  comercios, la liquidación del comercio y sus tarifas), Asientos (filtrados por cuenta, tipo, operación, periodo y
  por quién los registró; cada asiento como tabla o como cuentas T, con su operación, su reversión y su sello),
  Reservas y Sellos (lo que espera un sello, la cadena, sellar ahora y verificarla).
- **Dinero que entra y sale.** Pagos (lo que entregó el riel simulado, con las devoluciones, los reembolsos y el
  recorrido de cada pago), Dispersiones (solicitudes, lotes y respuestas del banco, con el recorrido de cada
  dispersión) y Tarifas (comisiones, IVA, retenciones y el plazo de liberación).
- **Control.** Conciliación (el cuadre de la conciliación, los archivos de liquidación y las diferencias, con sus
  ajustes para proponer y aprobar), Reportes (el balance de prueba) y Salud del sistema, más abajo.
- **Integraciones.** Webhooks (los destinos del webhook y sus entregas) y Tokens (los propietarios y los
  administradores crean, listan y revocan tokens de API).
- **Organización.** Su nombre, sus miembros con sus roles, y la bitácora de seguridad, que leen los propietarios y
  los administradores ([lo que guarda](security/controls.md#la-bitácora-de-seguridad)); cuando alguien había iniciado
  sesión, un evento nombra a quien actuó.
- **Riel y banco simulados**, aparte, al final del menú: no es parte del producto. Envía pagos a las llaves y a los
  códigos QR de las billeteras de demostración, enciende y apaga las fallas simuladas del riel y del banco,
  cierra el día de liquidación del riel y pide diferencias en un archivo de liquidación, cierra el día hábil del
  banco, consigna en el banco y muestra lo que recibió el receptor de prueba de webhooks.

El panel habla inglés y el español de Colombia ([ADR 283](adr/0283-the-panel-speaks-its-readers-language.md)): la
primera vez, en el idioma del navegador; luego, en el que se elija en el menú o encima del formulario de inicio de
sesión, que el panel recuerda en ese navegador. Las fechas, los números y el dinero se escriben como los escribe
ese idioma. La API responde en inglés, y el panel dice en el idioma del lector sus problemas y los textos que
escribe el backend; lo que escribió una persona, como la descripción de un asiento, lo muestra tal como se
escribió.

## El tablero

Primero, lo que pide atención: diferencias abiertas, ajustes que esperan aprobación, dispersiones demoradas,
destinos del webhook desactivados y entregas fallidas, invariantes que no se cumplen, asientos que llevan mucho
tiempo esperando un sello, y tokens a punto de vencer.

Luego, por moneda, la posición de la organización por función de sistema del plan de cuentas, su ecuación
contable y el indicador de fondos de los clientes; y su actividad de hoy, de los últimos siete y de los últimos
treinta días, con una gráfica por hora y por día. La mayoría de las cifras llevan a la pantalla que las muestra, y
[la guía de la API](api/README.md#el-tablero) dice qué es cada una.

Es una vista gerencial hecha con el plan de cuentas de ejemplo, no un estado financiero.

## Un pago

Cada pago dice quién lo pagó y cuándo, qué se le cobró cuando se acreditó, y qué se devolvió o se reembolsó de él.

![El desglose de un pago de COP 85.000,00: una comisión de COP 1.320,00, un IVA de COP 250,80 sobre la comisión y una retención en la fuente por renta de COP 1.275,00, cada uno con su porcentaje y su base. En total, COP 2.845,80 cobrados, y COP 82.154,20 para la billetera.](../captures/es/payment.webp)

*Lo que se le cobró a un pago, línea por línea, y lo que recibió su comercio.*

## Un asiento y una operación

Un asiento también se puede mostrar como cuentas T. Cada operación muestra su recorrido: sus asientos en orden, cada
uno en cuentas T, y su efecto neto en cada cuenta.

![Un asiento como cinco cuentas T, con los débitos a la izquierda y los créditos a la derecha: la cuenta de compensación del riel, la billetera del comercio, los ingresos por comisiones, el IVA por pagar y las retenciones por pagar. Debajo, la palabra «Cuadra»: los débitos y los créditos suman COP 87.845,80 cada uno.](../captures/es/t-accounts.webp)

*El asiento de ese pago, en cuentas T: sus débitos son iguales a sus créditos.*

## La liquidación de un comercio

En la billetera de un comercio, para los días que se pidan: lo que se les cobró a sus pagos, sus devoluciones,
reembolsos y dispersiones, y las comprobaciones que atan todo eso al libro mayor.

![La liquidación de un comercio, como una suma: el saldo inicial, más los pagos acreditados y lo demás que entró, menos una devolución, un reembolso, las dispersiones solicitadas y lo demás que salió. Da COP 2.150.183,82, el saldo de la billetera en el libro mayor, y tres comprobaciones dicen que se cumplen. Debajo, lo que se les cobró a los pagos, y las dispersiones.](../captures/es/settlement.webp)

*La liquidación del comercio en un periodo, atada al libro mayor.*

## Conciliación

El cuadre de la conciliación, los archivos de liquidación que envió el riel simulado, y las diferencias entre
ellos y el libro mayor, cada una con su tipo ([cómo funciona](reconciliation.md)).

![El cuadre de la conciliación: COP 570.300,00 en la cuenta de compensación según el libro mayor, COP 543.600,00 al cierre del último archivo de liquidación, tres diferencias abiertas y COP 0,00 sin explicar. Luego los tres archivos, conciliados; y las tres diferencias, cada una con su tipo y su monto: falta en el riel, falta en el libro mayor y duplicada.](../captures/es/reconciliation.webp)

*El libro mayor contra los archivos de liquidación del riel, y lo que dicen distinto.*

Cada diferencia tiene el asiento que la cerraría, con las cuentas y el monto que da la diferencia, para que un
miembro lo proponga y otro lo apruebe.

![Una diferencia del tipo monto distinto. El asiento que la cierra debita la cuenta de compensación del riel y acredita los fondos del riel por identificar, COP 12.000,00 cada uno. Debajo, el ajuste, aprobado: quién lo propuso, quién lo aprobó, y la nota que escribió cada uno.](../captures/es/difference.webp)

*Una diferencia cerrada por un asiento que una persona propuso y otra aprobó.*

## Salud del sistema

Las [invariantes](invariants.md) de la organización, que los propietarios y los administradores pueden evaluar
cuando lo pidan, con el historial de sus fallas. Y la bandeja de salida, los consumidores, las proyecciones y los
trabajos de fondo de todo el sistema, cada uno con un estado; todos menos las proyecciones dicen cuándo se
midieron. [La guía de la API](api/README.md#las-invariantes-y-la-salud-del-sistema) dice qué son estas cifras y sus
estados.

![La salud de todo el sistema: buena. En la bandeja de salida no espera nada. Tres consumidores, la proyección de movimientos, los webhooks y el lado del libro mayor en la conciliación, cada uno con 0 eventos de atraso, ninguno en reintentos y ninguno fallido. La proyección está lista.](../captures/es/health.webp)

*Los eventos que esperan para publicarse, y qué tan atrasado va cada consumidor.*

## El riel y el banco simulados

No es parte del producto: lo que está por fuera de él, [simulado](simulators.md). Una falla simulada actúa sobre la
operación siguiente, o sobre todas hasta que se apaga.

![La pantalla del riel simulado. Primero, el formulario para enviar un pago, a una llave o a un código QR. Luego seis fallas simuladas, todas apagadas: rechazo, orden lenta, confirmación lenta, duplicado, respuesta perdida y confirmación perdida.](../captures/es/simulator.webp)

*El riel simulado: un pago por enviar, y fallas simuladas por encender.*
