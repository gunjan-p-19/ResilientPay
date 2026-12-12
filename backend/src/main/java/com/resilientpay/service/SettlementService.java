package com.resilientpay.service;

import com.resilientpay.model.Account;
import com.resilientpay.model.ChannelType;
import com.resilientpay.model.PaymentTransaction;
import com.resilientpay.model.TransactionState;
import com.resilientpay.repository.AccountRepository;
import com.resilientpay.repository.PaymentTransactionRepository;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
public class SettlementService {

    private final AccountRepository accountRepository;
    private final PaymentTransactionRepository txRepository;

    public SettlementService(AccountRepository accountRepository, PaymentTransactionRepository txRepository) {
        this.accountRepository = accountRepository;
        this.txRepository = txRepository;
    }

    @PostConstruct
    public void seedDemoAccounts() {
        if (accountRepository.count() == 0) {
            accountRepository.saveAll(List.of(
                new Account("alice", "Alice", new BigDecimal("10000.00")),
                new Account("bob", "Bob (Merchant)", new BigDecimal("10000.00")),
                new Account("charlie", "Charlie", new BigDecimal("10000.00")),
                new Account("dev", "Dev", new BigDecimal("10000.00"))
            ));
        }
    }

    @Transactional
    public PaymentTransaction settleAtomically(
            String paymentIntentId,
            String ciphertextHash,
            String senderId,
            String receiverId,
            BigDecimal amount,
            ChannelType channel) {

        Account sender = accountRepository.findById(senderId)
            .orElseThrow(() -> new IllegalArgumentException("Unknown sender: " + senderId));
        Account receiver = accountRepository.findById(receiverId)
            .orElseThrow(() -> new IllegalArgumentException("Unknown receiver: " + receiverId));

        if (sender.getBalance().compareTo(amount) < 0) {
            throw new IllegalStateException("Insufficient balance for " + senderId);
        }

        sender.setBalance(sender.getBalance().subtract(amount));
        receiver.setBalance(receiver.getBalance().add(amount));
        accountRepository.save(sender);
        accountRepository.save(receiver);

        String receiptId = "rcpt_" + UUID.randomUUID().toString().substring(0, 8);
        PaymentTransaction tx = new PaymentTransaction(
            paymentIntentId,
            ciphertextHash,
            senderId,
            receiverId,
            amount,
            channel,
            TransactionState.SETTLED,
            receiptId
        );
        return txRepository.save(tx);
    }
}
