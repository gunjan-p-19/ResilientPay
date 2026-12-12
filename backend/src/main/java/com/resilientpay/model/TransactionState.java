package com.resilientpay.model;

public enum TransactionState {
    INITIATED,
    IN_FLIGHT,
    QUEUED_OUTBOX,
    ACK_LOST_RECONCILING,
    SETTLED,
    FAILED_FUNDS,
    TAMPER_REJECTED,
    REPLAY_REJECTED
}
