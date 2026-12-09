# 67. El banco simulado vive en el simulador, firmado como el riel, detrás de la interfaz de banco propia del libro mayor

[English](../../adr/0067-the-simulated-bank.md) <!-- source: sha256 f4f4a98717a1b46d -->

- Estado: aceptada; modifica [ADR 2](0002-module-boundaries.md) y [ADR 43](0043-simulator-state.md); modificada por [ADR 180](0180-documents-and-accounts-leave-masked.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Las dispersiones necesitan un banco: uno que reciba archivos, decida sobre ellos, lleve la cuenta de cada cliente y
publique sus respuestas. No se puede usar uno real, y un banco aparte le agregaría un contenedor y una imagen base a la
pila local. El simulador ya conoce a cada organización como un participante, firma cada mensaje con el secreto de ese
participante (ADR 42) y guarda su estado en el PostgreSQL de la pila (ADR 43).

## Opciones consideradas

1. Un servicio nuevo para el banco.
2. Un paquete del simulador, con un esquema propio, cuyo cliente es el participante de la organización, detrás de una
   interfaz propia del libro mayor.
3. Un banco falso dentro del libro mayor.

## Decisión

La opción 2.

- **Dónde.** El paquete `bank` del simulador del riel, con su estado en el esquema `bank`, que crea la V002 del
  simulador en su propio historial. No comparte ninguna tabla con el libro mayor ni con el riel, salvo los participantes
  que lee.
- **Quién.** El cliente del banco es la organización, con el identificador de participante que ya tiene en el
  simulador; su cuenta se abre la primera vez que se necesita. El módulo de dispersiones conoce al participante por
  medio de `RailParticipants`, del módulo de pagos, que inscribe a la organización la primera vez que un módulo la
  necesita.
- **Mensajes.** Sus endpoints de participante, bajo `/bank/v1` y sin reenvío desde el panel, reciben el archivo de un
  lote, listan la bandeja de salida después de un cursor, sirven un archivo publicado y responden cómo está un lote;
  cada solicitud y cada respuesta van firmadas con los mismos encabezados y secretos que las del riel. Sus archivos
  siguen ISO 20022: el lote es un pain.001.001.09 (CustomerCreditTransferInitiation); el reporte de estado, un
  pain.002.001.10 (CustomerPaymentStatusReport), en el que ACSC quiere decir pagada y RJCT, rechazada; y la devolución
  de una dispersión ya pagada, un camt.054.001.08 (BankToCustomerDebitCreditNotification). Los escribe y los lee el
  código de este repositorio a partir de las definiciones públicas, con las precauciones de los analizadores del riel, y
  no se han validado contra los esquemas oficiales. Cada archivo tiene un identificador, un tipo, un identificador de
  mensaje y su SHA-256; el mismo mensaje con los mismos bytes se recibe una vez, y con otros bytes se rechaza.
- **Su propia API**, bajo `/api/v1/bank` y sin autenticación, como la del riel (ADR 34): la fecha del día hábil y el
  cierre del día, las cuentas y los saldos, las consignaciones (una referencia que se usa una vez por cuenta), los
  archivos recibidos y publicados, los lotes, el directorio y las fallas simuladas. Desde el ADR 180 sirve solo el
  contenido de los archivos publicados, y muestra enmascarados las cuentas y los documentos de los lotes.
- **En el libro mayor**, el módulo le habla al banco por medio de `PayoutBank`, su propia interfaz: el directorio, armar
  el archivo de un lote, el envío, la bandeja de salida, una descarga, leer un archivo y el estado de un lote.
  `SimulatorBank` es su única implementación; firma con `RailSignatures`, del adaptador del riel, y escribe y lee XML
  con su `Xml`. Cambiar de banco es escribir otro adaptador.

## Consecuencias

- Ningún contenedor, imagen ni puerto nuevo; el estado del banco sobrevive a `make down` y `make up` con el resto.
- El banco, como el riel, es un simulador de este repositorio: no se conecta a ningún banco ni a ninguna cámara de
  compensación, sus datos son sintéticos y sus bancos de destino son ficticios, como lo dicen sus nombres.
- El módulo de dispersiones depende del módulo de pagos para el participante, y de su adaptador del simulador para las
  firmas y el XML; un banco de otro tipo traería los suyos.
- La API propia del simulador debe tener autenticación antes de correr en cualquier parte que no sea un portátil.
