package com.resilientpay.model;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "accounts")
public class Account {

    @Id
    @Column(length = 64)
    private String accountId;

    @Column(nullable = false)
    private String displayName;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal balance;

    @Version
    private Long version;

    protected Account() {}

    public Account(String accountId, String displayName, BigDecimal balance) {
        this.accountId = accountId;
        this.displayName = displayName;
        this.balance = balance;
    }

    public String getAccountId() { return accountId; }
    public String getDisplayName() { return displayName; }
    public BigDecimal getBalance() { return balance; }
    public void setBalance(BigDecimal balance) { this.balance = balance; }
    public Long getVersion() { return version; }
}
