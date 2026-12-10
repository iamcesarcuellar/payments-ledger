package com.iamcesarcuellar.ledger.benchmarks;

import com.iamcesarcuellar.ledger.payments.rail.simulator.RailMessages;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailSignatures;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.openjdk.jmh.annotations.Benchmark;

/**
 * What the ledger does with a message of the simulated rail before it touches the database: it checks its signature and
 * reads its XML. Twice for each payment that arrives: the transfer, and the confirmation that it was settled.
 */
public class RailBenchmark extends CoreBenchmark {

    private final byte[] key = "an-example-key-of-thirty-2-bytes".getBytes(StandardCharsets.US_ASCII);
    private final RailSignatures signatures = new RailSignatures(
            participant -> Optional.of(key),
            Duration.ofSeconds(30),
            Clock.fixed(Instant.parse("2026-12-07T20:30:00Z"), ZoneOffset.UTC));
    private final byte[] message = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08"><FIToFICstmrCdtTrf><GrpHdr>\
            <MsgId>M0198A6D25A1471118BBB0123456789AB</MsgId><CreDtTm>2026-12-07T20:30:00.000Z</CreDtTm>\
            <NbOfTxs>1</NbOfTxs><SttlmInf><SttlmMtd>CLRG</SttlmMtd><ClrSys><Prtry>SIMULATED-RAIL</Prtry></ClrSys>\
            </SttlmInf></GrpHdr><CdtTrfTxInf><PmtId><EndToEndId>E2E000000000000000012345678</EndToEndId>\
            <TxId>T0198A6D25A1472228CCC0123456789AB</TxId></PmtId><IntrBkSttlmAmt Ccy="COP">12500.00</IntrBkSttlmAmt>\
            <IntrBkSttlmDt>2026-12-07</IntrBkSttlmDt><AccptncDtTm>2026-12-07T20:29:59.900Z</AccptncDtTm>\
            <ChrgBr>SLEV</ChrgBr><Dbtr><Nm>Synthetic payer</Nm></Dbtr><DbtrAcct><Id><Othr><Id>4012345201</Id></Othr></Id>\
            </DbtrAcct><DbtrAgt><FinInstnId><ClrSysMmbId><MmbId>900001</MmbId></ClrSysMmbId></FinInstnId></DbtrAgt>\
            <CdtrAgt><FinInstnId><ClrSysMmbId><MmbId>900104</MmbId></ClrSysMmbId></FinInstnId></CdtrAgt><Cdtr>\
            <Nm>Synthetic merchant 1</Nm></Cdtr><CdtrAcct><Id><Othr><Id>0198a6d25a12</Id></Othr></Id><Prxy><Tp>\
            <Prtry>mobile</Prtry></Tp><Id>3995551234</Id></Prxy></CdtrAcct></CdtTrfTxInf></FIToFICstmrCdtTrf></Document>
            """.getBytes(StandardCharsets.UTF_8);
    private final RailSignatures.Signature signature =
            signatures.signRequest("900104", "POST", "/rail/v1/transfers", message);

    @Benchmark
    public boolean checkASignature() {
        return signatures.verifyRequest(signature, "POST", "/rail/v1/transfers", message);
    }

    @Benchmark
    public RailMessages.Transfer readATransfer() {
        return RailMessages.readTransfer(message);
    }
}
