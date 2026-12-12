package com.resilientpay.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(
    name = "payment_transactions",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_payment_intent_id", columnNames = "paymentIntentId"),
        @UniqueConstraint(name = "uk_ciphertext_hash", columnNames = "ciphertextHash")
    }
)
public class PaymentTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64)
    private String paymentIntentId;

    @Column(nullable = false, length = 64)
    private String ciphertextHash;

    @Column(nullable = false, length = 64)
    private String senderId;

    @Column(nullable = false, length = 64)
    private String receiverId;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private ChannelType settledChannel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private TransactionState state;

    @Column(nullable = false, length = 64)
    private String receiptId;

    @Column(nullable = false)
    private Instant settledAt;

    protected PaymentTransaction() {}

    public PaymentTransaction(
            String paymentIntentId,
            String ciphertextHash,
            String senderId,
            String receiverId,
            BigDecimal amount,
            ChannelType settledChannel,
            TransactionState state,
            String receiptId) {
        this.paymentIntentId = paymentIntentId;
        this.ciphertextHash = ciphertextHash;
        this.senderId = senderId;
        this.receiverId = receiverId;
        this.amount = amount;
        this.settledChannel = settledChannel;
        this.state = state;
        this.receiptId = receiptId;
        this.settledAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getPaymentIntentId() { return paymentIntentId; }
    public String getCiphertextHash() { return ciphertextHash; }
    public String getSenderId() { return senderId; }
    public String getReceiverId() { return receiverId; }
    public BigDecimal getAmount() { return amount; }
    public ChannelType getSettledChannel() { return settledChannel; }
    public TransactionState getState() { return state; }
    public String getReceiptId() { return receiptId; }
    public Instant getSettledAt() { return settledAt; }
}
