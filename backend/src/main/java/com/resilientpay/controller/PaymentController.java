package com.resilientpay.controller;

import com.resilientpay.model.Account;
import com.resilientpay.model.PaymentTransaction;
import com.resilientpay.repository.AccountRepository;
import com.resilientpay.repository.PaymentTransactionRepository;
import com.resilientpay.routing.AdaptiveRoutingEngine;
import com.resilientpay.routing.NetworkTelemetry;
import com.resilientpay.service.UnifiedIngestionService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@CrossOrigin(origins = "*")
public class PaymentController {

    private final UnifiedIngestionService ingestionService;
    private final AdaptiveRoutingEngine routingEngine;
    private final AccountRepository accountRepository;
    private final PaymentTransactionRepository txRepository;

    public PaymentController(
            UnifiedIngestionService ingestionService,
            AdaptiveRoutingEngine routingEngine,
            AccountRepository accountRepository,
            PaymentTransactionRepository txRepository) {
        this.ingestionService = ingestionService;
        this.routingEngine = routingEngine;
        this.accountRepository = accountRepository;
        this.txRepository = txRepository;
    }

    @PostMapping("/payments/ingest")
    public UnifiedIngestionService.IngestionResponse ingest(@RequestBody UnifiedIngestionService.IngestionRequest req) {
        return ingestionService.ingest(req);
    }

    @PostMapping("/routing/evaluate")
    public AdaptiveRoutingEngine.RoutingDecision evaluateRoute(@RequestBody NetworkTelemetry telemetry) {
        return routingEngine.evaluate(telemetry);
    }

    @GetMapping("/accounts")
    public List<Account> accounts() {
        return accountRepository.findAll();
    }

    @GetMapping("/ledger")
    public List<PaymentTransaction> ledger() {
        return txRepository.findAll();
    }

    @PostMapping("/chaos")
    public Map<String, Object> configureChaos(
            @RequestParam(required = false) Boolean backendCrash,
            @RequestParam(required = false) Boolean lostAck) {
        if (backendCrash != null) ingestionService.setBackendCrashFault(backendCrash);
        if (lostAck != null) ingestionService.setLostAckFault(lostAck);
        return Map.of(
            "backendCrash", ingestionService.isBackendCrashFault(),
            "lostAck", ingestionService.isLostAckFault()
        );
    }

    @PostMapping("/chaos/recover")
    public Map<String, Object> recoverBackend() {
        int drained = ingestionService.drainOutboxAfterRecovery();
        return Map.of("status", "RECOVERED", "drainedOutboxEvents", drained);
    }
}
