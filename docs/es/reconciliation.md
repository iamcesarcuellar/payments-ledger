# Conciliación contra el archivo de liquidación del riel

[English](../reconciliation.md) <!-- source: sha256 c23231ecd9d3ed95 -->

Cómo se comprueba el libro mayor cada día contra el riel, para quien opera la conciliación o la revisa.

El libro mayor lleva, en la cuenta de compensación del riel (1100, un activo en COP), lo que cada organización
tiene en el riel simulado de pagos inmediatos. Cada día que el riel cierra, le deja a cada participante un
archivo de liquidación con su posición; el libro mayor lo toma, empareja cada una de sus líneas con las líneas de
1100, le da un tipo a cada diferencia, y resuelve cada una que no se cierra sola con un asiento de ajuste que un
miembro propone y otro aprueba. Cada peso de 1100 queda explicado por un cuadre de la conciliación, que el
worker mide cada 10 segundos.

El riel y su archivo de liquidación son el simulador de este repositorio: nada de aquí viene de ningún sistema
real ni se conecta con ninguno, y cada cifra es sintética.

## Qué se concilia

La cuenta, no una tabla de operaciones (ADR 89). Cada línea de 1100 (las de pagos, devoluciones y reembolsos,
y también las de asientos manuales y reversiones) se explica con una línea de un archivo de liquidación, con un
ajuste aprobado o con su reversión; y cada línea de un archivo, con una línea de 1100 o con un ajuste.

## El día de liquidación y su archivo

El riel simulado liquida cada transferencia y cada devolución una por una y de inmediato. También tiene una fecha de
liquidación que avanza solo cuando alguien cierra el día, desde la API del simulador
(`POST /api/v1/settlement/day-closes`) o desde la sección Simulador del panel: un día calendario por cierre, sin
horas ni festivos (ADR 88). Cada transferencia y cada devolución que liquida un participante conserva la fecha
vigente cuando se liquidó; lo que se liquida mientras el día se cierra cae en ese día o en el siguiente, nunca en
los dos y nunca en ninguno.

Cada cierre escribe, para cada participante del libro mayor, el archivo de esa fecha, y lo deja en el buzón del
participante; un participante que no liquidó nada también recibe su archivo, así que su numeración no tiene
huecos. El archivo es un camt.053.001.08 (BankToCustomerStatement) de ISO 20022, armado por el código de este
repositorio a partir de las definiciones públicas: toma la estructura del estándar, y se valida contra el esquema
oficial solo cuando una persona descarga ese esquema ([Pruebas](testing.md#los-esquemas-oficiales-de-iso-20022)).
Dice la posición del participante en el día; no es una liquidación neta diferida. Lleva:

- un identificador de mensaje, un número por participante (desde 1, sin huecos) y la fecha;
- su periodo, como instantes: desde el corte del archivo anterior del participante (o su inscripción) hasta el corte
  de este cierre;
- su saldo inicial (el saldo final del archivo anterior; cero en el primero) y su saldo final (el inicial más los
  créditos menos los débitos);
- el conteo de sus líneas y las sumas de sus créditos y de sus débitos;
- una línea por cada transferencia liquidada al participante (un crédito: su monto, su fecha de liquidación, el
  identificador de transacción del riel y el identificador de extremo a extremo) y por cada devolución que envió el
  participante, entera o un reembolso (un débito: el identificador que le dio el participante y el de la
  transferencia que devuelve).

No lleva ningún nombre, documento, llave ni número de cuenta. Solo COP. Se escribe una sola vez con su SHA-256:
descargarlo da los mismos bytes cada vez.

El encabezado de un archivo, sus saldos y dos de sus líneas, del segundo día de la demostración (recortado; cada
cifra es sintética):

```xml
<Document xmlns="urn:iso:std:iso:20022:tech:xsd:camt.053.001.08">
  <BkToCstmrStmt>
    <GrpHdr><MsgId>01a21ed113637c0885feabcc922981ce</MsgId><CreDtTm>2026-11-27T21:02:28.195Z</CreDtTm></GrpHdr>
    <Stmt>
      <Id>100003-20261128</Id>
      <ElctrncSeqNb>2</ElctrncSeqNb>
      <CreDtTm>2026-11-27T21:02:28.195Z</CreDtTm>
      <FrToDt><FrDtTm>2026-11-27T21:02:21.304Z</FrDtTm><ToDtTm>2026-11-27T21:02:28.195Z</ToDtTm></FrToDt>
      <Acct><Id><Othr><Id>100003</Id><SchmeNm><Prtry>SIMULATED-RAIL-PARTICIPANT</Prtry></SchmeNm></Othr></Id>
        <Ccy>COP</Ccy><Svcr><FinInstnId><Othr><Id>SIMULATED-RAIL</Id></Othr></FinInstnId></Svcr></Acct>
      <Bal><Tp><CdOrPrtry><Cd>OPBD</Cd></CdOrPrtry></Tp><Amt Ccy="COP">277800.00</Amt><CdtDbtInd>CRDT</CdtDbtInd>
        <Dt><Dt>2026-11-28</Dt></Dt></Bal>
      <Bal><Tp><CdOrPrtry><Cd>CLBD</Cd></CdOrPrtry></Tp><Amt Ccy="COP">528100.00</Amt><CdtDbtInd>CRDT</CdtDbtInd>
        <Dt><Dt>2026-11-28</Dt></Dt></Bal>
      <TxsSummry>
        <TtlNtries><NbOfNtries>6</NbOfNtries><Sum>250300.00</Sum>
          <TtlNetNtry><Amt>250300.00</Amt><CdtDbtInd>CRDT</CdtDbtInd></TtlNetNtry></TtlNtries>
        <TtlCdtNtries><NbOfNtries>6</NbOfNtries><Sum>250300.00</Sum></TtlCdtNtries>
        <TtlDbtNtries><NbOfNtries>0</NbOfNtries><Sum>0.00</Sum></TtlDbtNtries>
      </TxsSummry>
      <Ntry>
        <NtryRef>2</NtryRef><Amt Ccy="COP">27300.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts><Cd>BOOK</Cd></Sts>
        <BookgDt><DtTm>2026-11-27T21:02:26.650Z</DtTm></BookgDt><ValDt><Dt>2026-11-28</Dt></ValDt>
        <BkTxCd><Prtry><Cd>TRANSFER</Cd><Issr>SIMULATED-RAIL</Issr></Prtry></BkTxCd>
        <NtryDtls><TxDtls><Refs><EndToEndId>DEMOMKT0010</EndToEndId>
          <TxId>01a21ed1-0d49-7179-b0d6-bccbe6f5f61c</TxId></Refs></TxDtls></NtryDtls>
      </Ntry>
      <Ntry>
        <NtryRef>3</NtryRef><Amt Ccy="COP">27300.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts><Cd>BOOK</Cd></Sts>
        <BookgDt><DtTm>2026-11-27T21:02:26.650Z</DtTm></BookgDt><ValDt><Dt>2026-11-28</Dt></ValDt>
        <BkTxCd><Prtry><Cd>TRANSFER</Cd><Issr>SIMULATED-RAIL</Issr></Prtry></BkTxCd>
        <NtryDtls><TxDtls><Refs><EndToEndId>DEMOMKT0010</EndToEndId>
          <TxId>01a21ed1-0d49-7179-b0d6-bccbe6f5f61c</TxId></Refs></TxDtls></NtryDtls>
      </Ntry>
    </Stmt>
  </BkToCstmrStmt>
</Document>
```

Las líneas 2 y 3 son la misma transferencia dos veces: la duplicada que la demostración le pidió al simulador que
pusiera. La fecha de liquidación (28 de noviembre de 2026) es la del propio riel, que avanza un día por cierre; los
instantes son los de los momentos en que la demostración cerró los días. Una devolución enviada es un débito
(`DBIT`); su código, `RETURN`; sus referencias, el identificador que el participante le dio a la devolución
(`AcctOwnrTxId`) y la transferencia que devuelve (`TxId`).

## Cómo se recibe un archivo

El worker lee cada 30 segundos el buzón de cada organización inscrita en el riel; un miembro con
`reconciliation.resolve` lo lee de inmediato (`POST /api/v1/reconciliation/mailbox/read`,
**Leer el buzón ahora** en el panel). Cada entrada del buzón posterior al cursor de la organización se descarga,
firmada como cada mensaje del riel, por fuera de cualquier transacción, se comprueba contra su SHA-256 y se registra
una sola vez (ADR 90):

- un archivo que se guarda por primera vez, completo, con su SHA-256 y sus líneas, que nunca cambian;
- el mismo mensaje con el mismo contenido: una repetición, que se registra y se cuenta, sin efecto;
- el mismo mensaje, o el mismo número, con otro contenido: un conflicto, que se registra y se rechaza.

Antes de que se aplique nada, el archivo se valida completo: es del participante de la organización y está en
COP; su conteo, sus sumas y su saldo final coinciden con sus líneas; su número sigue al del archivo anterior y
abre en el saldo final de ese archivo. Un archivo que no cuadra se guarda como **rejected**, con el motivo,
y nunca se aplica; uno que llega antes del archivo al que sigue se guarda como **waiting_previous**; uno válido
queda **validated**.

## El lado del libro mayor

Un segundo consumidor del tópico de movimientos, `reconciliation-movements`, guarda una sola vez cada línea de la
cuenta de compensación del riel de cada organización, con la referencia del riel de la operación de la que viene
(ADR 91), que le pide al punto de entrada de solo lectura de payments: de un pago, el identificador de
transacción del riel; de una devolución o de un reembolso, el identificador que la organización le dio ante el riel.
Una línea sin una operación así (un asiento manual) no tiene ninguna. El consumidor tiene una bandeja de entrada,
offsets confirmados a mano, tópicos de reintentos y un tópico de fallidos; su atraso aparece en
**Salud del sistema** del panel (`GET /api/v1/health`).

Dos cosas se explican sin el riel: una línea y su reversión se explican entre sí; y las líneas de un asiento
de ajuste pertenecen a su diferencia, nunca a algo por emparejar.

## El emparejamiento

El worker concilia un archivo cuando está validado, el archivo anterior está conciliado y la copia de 1100
del libro mayor está completa hasta el corte del archivo: el consumidor tiene cada línea registrada antes de
ese corte (el libro mayor lo dice con los débitos y los créditos de 1100 antes del corte, a los que la copia
debe ser igual). Mientras tanto, el archivo dice que está validado y en espera. Así, la demora del consumidor nunca
inventa una diferencia (ADR 92).

El resultado es una función de dos conjuntos, las líneas de los archivos y las líneas de 1100, no del orden en que
llegaron; volver a ejecutarlo no cambia nada. Cada línea pertenece como mucho a un **elemento**: una operación del
riel por su referencia y su sentido (un crédito del archivo es un débito de 1100; un débito del archivo, un crédito
de 1100), sin importar cuántas líneas de 1100 tenga (una devolución con cargos llega a 1100 en dos); una línea
que un archivo repite; o una línea de 1100 sin referencia, con su reversión. Lo que le falta a un elemento es lo que
dice el archivo menos lo que dice el libro mayor menos lo que sumaron los ajustes aprobados; un elemento al que le
falta algo tiene exactamente una diferencia abierta por ese monto. No hay tolerancias ni emparejamientos
aproximados.

El monto de una diferencia es lo que le falta a su elemento, como efecto en la posición de la organización en el
riel: un crédito del archivo y un débito de 1100 suman, un débito del archivo y un crédito de 1100 restan.
**Positivo**: el riel dice que la organización tiene más de lo que dice el libro mayor. **Negativo**: menos.

## Los cinco tipos

Una clasificación de este producto (ADR 93):

![Dos listas lado a lado, lo que dice el libro mayor y lo que dice el archivo del riel. A, 50.000 en los dos: coinciden. B, solo en el archivo: falta en el libro mayor. C, solo en el libro mayor: falta en el riel. D, 10.000 en el libro mayor y 10.500 en el archivo: monto distinto. E, una vez en el libro mayor y dos veces en el archivo: duplicada. F, en un archivo posterior, cuando el libro mayor ya lo había ajustado: tardía.](drawings/two-lists.svg)

| Tipo | Cuándo | Monto |
| --- | --- | --- |
| `missing_in_ledger` | Una línea de un archivo a la que no responde ninguna línea de 1100 | Lo que dice el archivo |
| `missing_in_rail` | Una línea de 1100 registrada antes del corte del archivo que ningún archivo trae, y que ninguna reversión explica | Menos lo que dice el libro mayor |
| `amount_mismatch` | La misma referencia y el mismo sentido en los dos lados, con otro monto; siguen emparejados | El archivo menos el libro mayor |
| `duplicate` | Una línea de un archivo cuya referencia y cuyo sentido trae una línea anterior, de ese archivo o de uno anterior | Lo que dice la línea |
| `late` | Lo que faltaba aparece después de que se aprobó su ajuste: su asiento deshace ese ajuste | Menos el ajuste |

Cómo se cierra una diferencia:

- **adjusted**, cuando otro miembro aprueba su asiento de ajuste;
- **late**, por sí sola, sin asiento y diciendo cuánto tardó la parte que faltaba, cuando aparece en un archivo
  posterior o el libro mayor la registra después del corte, mientras la diferencia no tiene un ajuste aprobado; una
  propuesta pendiente se cancela con ese motivo;
- **reversed**, por sí sola y sin asiento, cuando llega la reversión de su línea.

Cuando lo que llega encuentra un ajuste aprobado, se abre una diferencia `late` cuyo asiento lo deshace. Una
línea que el riel demora un día (tardía) aparece como falta en el riel hasta que el siguiente archivo la trae.

## Cómo se resuelve: el asiento de ajuste

Nadie escribe cuentas ni montos: la diferencia los fija (ADR 94). El asiento tiene dos líneas, por el valor absoluto
del monto de la diferencia, en cuentas del plan de cuentas de ejemplo del producto (no el PUC ni ningún catálogo
oficial):

| Caso | Débito | Crédito | Por qué |
| --- | --- | --- | --- |
| Positivo: el riel dice que hay más | 1100 Compensación del riel de pagos inmediatos | 2800 Fondos del riel por identificar | No es un ingreso: es dinero de alguien que el libro mayor no ha identificado |
| Negativo: el riel dice que hay menos | 5300 Ajustes de conciliación | 1100 Compensación del riel de pagos inmediatos | La organización asume el faltante hasta que lo recupere |
| Tardía: deshace un ajuste anterior | La cuenta del crédito del asiento anterior | La cuenta del débito del asiento anterior | El inverso de ese asiento, en sus mismas dos cuentas |

Después del asiento, el libro mayor y el archivo dicen lo mismo de ese elemento. El asiento es del tipo
`reconciliation_adjustment`, su origen es el ajuste aprobado (un asiento por ajuste, y así lo mantiene la base de
datos; el tipo de origen conserva un nombre anterior, `reconciliation_resolution`, porque los asientos sellados lo
llevan), y nunca se reversa a mano. Es una anotación interna de este producto.

**Dos personas** (ADR 95): un miembro con `reconciliation.resolve` (propietario, administrador, operador) lo
propone, con una nota; otro miembro con `reconciliation.approve` (propietario, administrador) lo aprueba
(el asiento se registra en la misma transacción; si el libro mayor lo rechaza, no se aprueba nada) o lo rechaza con
una nota. Quien lo propuso nunca decide, y la base de datos también lo rechaza; quien lo propuso puede retirarlo.
Como mucho, una propuesta pendiente por diferencia; rechazada o retirada, la diferencia sigue abierta y admite otra.
Una organización con un solo miembro no puede aprobar nada. Proponer, aprobar, rechazar y retirar llevan un
Idempotency-Key.

## El cuadre de la conciliación

Para cada organización, en todo momento (ADR 96):

```
balance of 1100 in the ledger = closing balance of the last reconciled file + in transit − Σ open differences
```

En tránsito es lo que el libro mayor registró en 1100 después del corte de ese archivo y todavía no está emparejado;
cada diferencia abierta cuenta con su signo. Lo que sobra de la igualdad no es una diferencia más: queda
**sin explicar**, se muestra con su monto en el panel, el worker lo mide cada 10 segundos en el medidor
`ledger.reconciliation.unexplained`, y debe ser cero. Una línea confirmada tarde, con un instante anterior al corte,
aparece ahí hasta la siguiente corrida del worker, unos segundos después; cualquier otra cosa es un defecto del
producto. Cada archivo conciliado guarda su foto: los saldos en ese momento, las líneas emparejadas y las diferencias
abiertas por tipo.

## Diferencias puestas a propósito

El simulador pone diferencias en el próximo archivo de un participante cuando se le piden (ADR 97), desde su API
(`PUT /api/v1/settlement/requests/<participant>`) o desde el panel: un número de líneas **omitidas** (una
transferencia que nunca aparece), **fantasma** (una transferencia que nunca se recibió), **alteradas** (otro monto),
**duplicadas** (dos veces) y **tardías** (en el archivo del día siguiente, con su fecha de liquidación original).
Toma las líneas del archivo en orden ascendente de su referencia, y los tipos en el orden omitida, tardía (solo
transferencias), alterada, duplicada (cualquier línea); ninguna línea toma dos; lo que se queda sin línea no se
aplica y así lo dice. El archivo sigue cuadrando consigo mismo. Cada diferencia puesta queda listada
(`GET /api/v1/settlement/differences`), para que cada una se pueda comparar con lo que encontró la conciliación. El
buzón también puede publicar un archivo dos veces (la falla simulada `repeated_file`).

## Dónde verla

La sección **Conciliación** del panel muestra el cuadre de la conciliación, los archivos con su estado y su foto,
y las diferencias con los dos lados, el asiento que registrarían y su historial; **Simulador** cierra el día del
riel y pide diferencias. La API está bajo `/api/v1/reconciliation` (archivos de liquidación, diferencias,
ajustes, el cuadre y la lectura del buzón), y sus hechos salen como eventos de `ledger.reconciliation.v1`
([Eventos](events/README.md)).

## Límites conocidos

- **Una diferencia que podría abrirse y cerrarse sola.** Una devolución que deshace cargos llega a 1100 en dos
  asientos. Si una corrida llega cuando la copia tiene uno de ellos y no el otro, puede abrir una diferencia,
  que la siguiente corrida cierra como tardía.
- **Líneas que ningún archivo concilia.** La copia de 1100 guarda las líneas de cada organización, también las de
  una que no es participante del riel y tiene ahí asientos propios.
