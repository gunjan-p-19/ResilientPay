package com.resilientpay;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.resilientpay.model.ChannelType;
import com.resilientpay.model.TransactionState;
import com.resilientpay.security.CryptoEnvelopeService;
import com.resilientpay.service.UnifiedIngestionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
class CryptoAndReplaySecurityTest {

    @Autowired private CryptoEnvelopeService cryptoService;
    @Autowired private UnifiedIngestionService ingestionService;
    @Autowired private ObjectMapper objectMapper;

    @Test
    void singleBitTamperIsRejectedBeforeLedger() throws Exception {
        String intentId = "pi_tamper_" + UUID.randomUUID().toString().substring(0, 6);
        var payload = new UnifiedIngestionService.PaymentPayload(
            intentId, "alice", "bob", new BigDecimal("250.00"), UUID.randomUUID().toString(), Instant.now().toEpochMilli()
        );
        var env = cryptoService.encryptAndSign(objectMapper.writeValueAsString(payload));

        byte[] raw = Base64.getDecoder().decode(env.ciphertextBase64());
        raw[raw.length - 1] ^= 0x01; // Flip 1 bit
        String tamperedB64 = Base64.getEncoder().encodeToString(raw);

        var res = ingestionService.ingest(new UnifiedIngestionService.IngestionRequest(
            intentId, ChannelType.DTN_MESH, tamperedB64, env.signatureBase64()
        ));
        assertEquals(TransactionState.TAMPER_REJECTED, res.state());
    }

    @Test
    void expiredReplayPacketIsRejected() throws Exception {
        String intentId = "pi_replay_" + UUID.randomUUID().toString().substring(0, 6);
        long twentyFiveHoursAgo = Instant.now().toEpochMilli() - (25L * 3600_000L);
        var payload = new UnifiedIngestionService.PaymentPayload(
            intentId, "alice", "bob", new BigDecimal("250.00"), UUID.randomUUID().toString(), twentyFiveHoursAgo
        );
        var env = cryptoService.encryptAndSign(objectMapper.writeValueAsString(payload));

        var res = ingestionService.ingest(new UnifiedIngestionService.IngestionRequest(
            intentId, ChannelType.GATEWAY, env.ciphertextBase64(), env.signatureBase64()
        ));
        assertEquals(TransactionState.REPLAY_REJECTED, res.state());
    }
}
