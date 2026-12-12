package com.resilientpay.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.resilientpay.model.ChannelType;
import com.resilientpay.model.OutboxEvent;
import com.resilientpay.model.PaymentTransaction;
import com.resilientpay.model.TransactionState;
import com.resilientpay.repository.OutboxEventRepository;
import com.resilientpay.repository.PaymentTransactionRepository;
import com.resilientpay.security.CryptoEnvelopeService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Unified Payment Ingestion Pipeline across all communication channels.
 * Guarantees at-least-once delivery attempts -> effectively-once financial settlement.
 */
@Service
public class UnifiedIngestionService {

    public record PaymentPayload(
        String paymentIntentId,
        String senderId,
        String receiverId,
        BigDecimal amount,
        String nonce,
        long signedAtEpochMs
    ) {}

    public record IngestionRequest(
        String paymentIntentId,
        ChannelType channel,
        String ciphertextBase64,
        String signatureBase64
    ) {}

    public record IngestionResponse(
        String paymentIntentId,
        TransactionState state,
        String receiptId,
        boolean deduplicated,
        String detail
    ) {}

    private final CryptoEnvelopeService cryptoService;
    private final IdempotencyService idempotencyService;
    private final SettlementService settlementService;
    private final PaymentTransactionRepository txRepository;
    private final OutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;
    private final long freshnessWindowMs;

    private final AtomicBoolean backendCrashFault = new AtomicBoolean(false);
    private final AtomicBoolean lostAckFault = new AtomicBoolean(false);

    public UnifiedIngestionService(
            CryptoEnvelopeService cryptoService,
            IdempotencyService idempotencyService,
            SettlementService settlementService,
            PaymentTransactionRepository txRepository,
            OutboxEventRepository outboxRepository,
            ObjectMapper objectMapper,
            @Value("${resilientpay.freshness-window-hours:24}") long freshnessWindowHours) {
        this.cryptoService = cryptoService;
        this.idempotencyService = idempotencyService;
        this.settlementService = settlementService;
        this.txRepository = txRepository;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
        this.freshnessWindowMs = freshnessWindowHours * 3600_000L;
    }

    public IngestionResponse ingest(IngestionRequest req) {
        // 1. Chaos: Backend crash -> buffer in durable Outbox table
        if (backendCrashFault.get()) {
            try {
                outboxRepository.save(new OutboxEvent(
                    req.paymentIntentId(),
                    req.channel(),
                    objectMapper.writeValueAsString(req)
                ));
            } catch (Exception e) {
                throw new RuntimeException("Failed to persist outbox event", e);
            }
            return new IngestionResponse(req.paymentIntentId(), TransactionState.QUEUED_OUTBOX, null, false,
                "Backend offline: envelope safely buffered in persistent outbox");
        }

        // 2. Verify Ed25519 signature + decrypt RSA-OAEP/AES-256-GCM payload
        PaymentPayload payload;
        String ciphertextHash;
        try {
            String json = cryptoService.verifyAndDecrypt(req.ciphertextBase64(), req.signatureBase64());
            payload = objectMapper.readValue(json, PaymentPayload.class);
            ciphertextHash = cryptoService.sha256Hex(req.ciphertextBase64());
        } catch (Exception ex) {
            return new IngestionResponse(req.paymentIntentId(), TransactionState.TAMPER_REJECTED, null, false,
                "Cryptographic verification failed: " + ex.getMessage());
        }

        // 3. Replay freshness check (24h window)
        long ageMs = Instant.now().toEpochMilli() - payload.signedAtEpochMs();
        if (ageMs > freshnessWindowMs || ageMs < -300_000L) {
            return new IngestionResponse(payload.paymentIntentId(), TransactionState.REPLAY_REJECTED, null, false,
                "Replay rejected: packet timestamp outside 24h freshness window");
        }

        // 4. Atomic cross-channel idempotency claim (Redis SET NX / atomic CAS)
        boolean claimed = idempotencyService.tryClaim(payload.paymentIntentId());
        if (!claimed) {
            Optional<PaymentTransaction> existing = txRepository.findByPaymentIntentId(payload.paymentIntentId());
            String existingReceipt = existing.map(PaymentTransaction::getReceiptId).orElse("PENDING_COMMIT");
            return new IngestionResponse(payload.paymentIntentId(), TransactionState.SETTLED, existingReceipt, true,
                "Cross-channel duplicate blocked atomically; returning original receipt");
        }

        // 5. Atomic DB ledger debit/credit
        try {
            PaymentTransaction tx = settlementService.settleAtomically(
                payload.paymentIntentId(),
                ciphertextHash,
                payload.senderId(),
                payload.receiverId(),
                payload.amount(),
                req.channel()
            );

            // 6. Chaos: Lost ACK after commit (simulates mid-payment disconnect)
            if (lostAckFault.get()) {
                return new IngestionResponse(payload.paymentIntentId(), TransactionState.ACK_LOST_RECONCILING, null, false,
                    "Chaos fault: transaction committed, HTTP ACK dropped to client");
            }

            return new IngestionResponse(payload.paymentIntentId(), TransactionState.SETTLED, tx.getReceiptId(), false,
                "Settled atomically via " + req.channel());
        } catch (Exception ex) {
            idempotencyService.releaseClaim(payload.paymentIntentId());
            return new IngestionResponse(payload.paymentIntentId(), TransactionState.FAILED_FUNDS, null, false,
                ex.getMessage());
        }
    }

    public int drainOutboxAfterRecovery() {
        backendCrashFault.set(false);
        List<OutboxEvent> pending = outboxRepository.findByProcessedFalseOrderByCreatedAtAsc();
        int drained = 0;
        for (OutboxEvent evt : pending) {
            try {
                IngestionRequest req = objectMapper.readValue(evt.getEnvelopeJson(), IngestionRequest.class);
                ingest(req);
                evt.setProcessed(true);
                outboxRepository.save(evt);
                drained++;
            } catch (Exception ignored) {}
        }
        return drained;
    }

    public void setBackendCrashFault(boolean enabled) { backendCrashFault.set(enabled); }
    public void setLostAckFault(boolean enabled) { lostAckFault.set(enabled); }
    public boolean isBackendCrashFault() { return backendCrashFault.get(); }
    public boolean isLostAckFault() { return lostAckFault.get(); }
}
