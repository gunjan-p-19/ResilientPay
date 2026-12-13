package com.resilientpay;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.resilientpay.model.Account;
import com.resilientpay.model.ChannelType;
import com.resilientpay.repository.AccountRepository;
import com.resilientpay.security.CryptoEnvelopeService;
import com.resilientpay.service.UnifiedIngestionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class CrossChannelIdempotencyConcurrencyTest {

    @Autowired private CryptoEnvelopeService cryptoService;
    @Autowired private UnifiedIngestionService ingestionService;
    @Autowired private AccountRepository accountRepository;
    @Autowired private ObjectMapper objectMapper;

    @Test
    void fiveConcurrentCrossChannelDeliveriesSettleExactlyOnce() throws Exception {
        Account aliceBefore = accountRepository.findById("alice").orElseThrow();
        BigDecimal startBalance = aliceBefore.getBalance();

        String intentId = "pi_conc_" + UUID.randomUUID().toString().substring(0, 8);
        var payload = new UnifiedIngestionService.PaymentPayload(
            intentId, "alice", "bob", new BigDecimal("500.00"), UUID.randomUUID().toString(), Instant.now().toEpochMilli()
        );
        var env = cryptoService.encryptAndSign(objectMapper.writeValueAsString(payload));

        List<ChannelType> channels = List.of(
            ChannelType.HTTPS, ChannelType.SMS_USSD, ChannelType.GATEWAY, ChannelType.DTN_MESH, ChannelType.DTN_MESH
        );

        ExecutorService pool = Executors.newFixedThreadPool(5);
        CountDownLatch gate = new CountDownLatch(1);
        List<Future<UnifiedIngestionService.IngestionResponse>> futures = channels.stream()
            .map(ch -> pool.submit(() -> {
                gate.await();
                return ingestionService.ingest(new UnifiedIngestionService.IngestionRequest(
                    intentId, ch, env.ciphertextBase64(), env.signatureBase64()
                ));
            })).toList();

        gate.countDown();
        long settledFirst = 0;
        long deduplicated = 0;
        for (var f : futures) {
            var res = f.get(10, TimeUnit.SECONDS);
            if (res.deduplicated()) deduplicated++;
            else settledFirst++;
        }
        pool.shutdown();

        assertEquals(1, settledFirst, "Exactly one channel must perform settlement");
        assertEquals(4, deduplicated, "Four concurrent cross-channel arrivals must be deduplicated");

        Account aliceAfter = accountRepository.findById("alice").orElseThrow();
        assertEquals(0, startBalance.subtract(new BigDecimal("500.00")).compareTo(aliceAfter.getBalance()),
            "Sender must be debited exactly ₹500 once");
    }
}
