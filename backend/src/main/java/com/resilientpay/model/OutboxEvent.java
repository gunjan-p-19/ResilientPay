package com.resilientpay.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "outbox_events")
public class OutboxEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64)
    private String paymentIntentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private ChannelType channel;

    @Lob
    @Column(nullable = false)
    private String envelopeJson;

    @Column(nullable = false)
    private boolean processed = false;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    protected OutboxEvent() {}

    public OutboxEvent(String paymentIntentId, ChannelType channel, String envelopeJson) {
        this.paymentIntentId = paymentIntentId;
        this.channel = channel;
        this.envelopeJson = envelopeJson;
    }

    public Long getId() { return id; }
    public String getPaymentIntentId() { return paymentIntentId; }
    public ChannelType getChannel() { return channel; }
    public String getEnvelopeJson() { return envelopeJson; }
    public boolean isProcessed() { return processed; }
    public void setProcessed(boolean processed) { this.processed = processed; }
}
