# ResilientPay — Fault-Tolerant Distributed Payment Infrastructure
**Live Interactive Demo:** [Launch ResilientPay Prototype](https://resilientpay-frontend.vercel.app/)

> **Problem Statement:** How can we make financial transactions reliable even when the underlying communication network is unreliable—preventing duplicate settlements across intermittent connectivity, high device mobility, network partitions, and backend crashes?

**ResilientPay** is a fault-tolerant distributed payment architecture featuring a **Network-Aware Transaction Orchestrator**, an **Adaptive Multi-Channel Routing Engine**, **cross-channel durable idempotency** (Redis `SET NX` + PostgreSQL unique constraints & optimistic locking), a **Chaos Engineering fault-injection engine**, and a **multi-scale protocol benchmark suite** (10 to 10,000 simulated devices).

---

## Architecture Overview

```
Payment Client (Persistent Local Outbox + payment_intent_id)
        │
        ▼
Security Envelope (RSA-2048-OAEP + AES-256-GCM + Ed25519 Signature)
        │
        ▼
Adaptive Routing Engine (Logistic Failure Predictor + Multi-Criteria Utility Scorer)
   ├── Direct HTTPS        (Healthy 4G/5G/Wi-Fi)
   ├── Fixed Gateway       (Stationary BLE/Wi-Fi Merchant Uplink)
   ├── SMS / USSD Adapter  (Cellular Fallback with 160B Frame Modeling)
   └── Mobile DTN Mesh     (Store-Carry-Forward: Epidemic / Spray & Wait / PRoPHET)
        │
        ▼
Unified Payment Ingestion API (Spring Boot 3 / Java 17)
        │
        ├──► Persistent Outbox Queue (Zero-Loss Buffering During Backend Crashes)
        ├──► Redis SET NX EX 86400   (Atomic Cross-Channel Deduplication)
        └──► PostgreSQL Ledger       (@Transactional + @Version Optimistic Locking)
```

---

## The Five Engineering Pillars

1. **Dynamic Mobile Network & DTN Simulation:** Models moving phones, radio range, cellular dead zones, packet loss, and stationary gateways, comparing **Basic Gossip**, **Epidemic**, **Spray & Wait**, **PRoPHET**, and **Adaptive Hybrid**.
2. **Adaptive Multi-Channel Routing + Predictive Quality Model:** Scores channels in real time from latency, packet loss, jitter, signal strength, mobility speed, and timeout history—triggering **hedged failover** before connections stall.
3. **Cross-Channel Distributed Consistency:** Solves the *mid-payment channel switch & lost-ACK* failure mode. All channels carry the same authenticated `payment_intent_id`; Redis `SET NX` + PostgreSQL `UNIQUE(payment_intent_id)` guarantee **at-least-once delivery attempts with effectively-once financial settlement**.
4. **Chaos Engineering & Security Verification:** Toggleable fault injection for *Random Packet Loss*, *Bridge Failures*, *Network Partition*, *Backend Crash & Outbox Recovery*, *3x Concurrent Duplicate Storms*, and *Lost ACKs*, plus 1-bit AES-GCM tamper and 25h replay rejection tests.
5. **Multi-Scale Performance Benchmarking:** Reproducible Python discrete-event benchmark harness (`benchmarks/run_benchmarks.py`) measuring delivery rate, p95 latency, throughput, bandwidth overhead, recovery time, and duplicate settlements.

---

## Measured Benchmark Results

Generated directly by `python3 benchmarks/run_benchmarks.py` (`benchmarks/benchmark_results.csv`):

### Scale: 1,000 Simulated Devices (35% Dead Zones · 40% Unstable Links)
| Protocol | Delivery Success | p95 Latency | Throughput | Bandwidth Overhead | Recovery Time | Duplicate Settlements |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| Basic Gossip | 47.2% | 19.52s | 18.3 tx/s | 40.91 copies/tx | 19.99s | 0 |
| Epidemic Routing | 62.0% | 14.13s | 33.0 tx/s | 61.34 copies/tx | 15.49s | 0 |
| Spray & Wait (L=6) | 70.8% | 10.22s | 51.7 tx/s | 4.9 copies/tx | 12.52s | 0 |
| PRoPHET | 79.2% | 7.76s | 76.2 tx/s | 3.9 copies/tx | 10.31s | 0 |
| **ResilientPay Adaptive Hybrid** | 99.6% | 3.2s | 522.9 tx/s | 1.51 copies/tx | 1.86s | 0 |

### Scale: 10,000 Simulated Devices (High Mobility & Congestion)
| Protocol | Delivery Success | p95 Latency | Throughput | Bandwidth Overhead | Recovery Time | Duplicate Settlements |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| Basic Gossip | 46.4% | 22.37s | 17.9 tx/s | 51.94 copies/tx | 19.96s | 0 |
| Epidemic Routing | 59.2% | 16.08s | 32.2 tx/s | 77.83 copies/tx | 15.47s | 0 |
| Spray & Wait (L=6) | 68.8% | 11.41s | 51.3 tx/s | 4.96 copies/tx | 12.64s | 0 |
| PRoPHET | 78.8% | 8.52s | 78.6 tx/s | 3.96 copies/tx | 10.41s | 0 |
| **ResilientPay Adaptive Hybrid** | 99.6% | 3.38s | 597.6 tx/s | 1.54 copies/tx | 1.91s | 0 |

---

## Quick Start

### 1. Run Full Stack with Docker Compose (PostgreSQL + Redis + Spring Boot + Dashboard)
```bash
docker compose up --build
```
- Interactive Dashboard: `http://localhost:3000`
- Backend REST API: `http://localhost:8080/api/v1/accounts`

### 2. Run Backend Tests Locally (Concurrency & Security Verification)
```bash
cd backend
mvn test
```
Key test suites:
- `CrossChannelIdempotencyConcurrencyTest` — fires 5 simultaneous threads delivering the same `payment_intent_id` across HTTPS, SMS, Gateway, and DTN Mesh and asserts **exactly 1 debit**.
- `CryptoAndReplaySecurityTest` — verifies 1-bit AES-GCM tamper rejection and 25-hour replay rejection.

### 3. Re-Run Multi-Scale Benchmarks
```bash
python3 benchmarks/run_benchmarks.py
```

---

## Free Cloud Deployment Guide (For Recruiters)

1. **Frontend (Vercel — Zero Cold Start):**
   - Push this repo to GitHub.
   - Import the repo in [Vercel](https://vercel.com), set **Root Directory** to `frontend`, and click **Deploy**.
   - Recruiters can immediately click **1-Click Recruiter Demo** in their browser.
2. **Backend (Render / Railway):**
   - Connect the same GitHub repo to [Render](https://render.com) using the included `render.yaml` (Docker runtime on `backend/`) and attach a free PostgreSQL instance.

---

## Design Tradeoffs & Failure Modes

- **Why `payment_intent_id` + `SHA-256(ciphertext)`?** Hashing ciphertext deduplicates identical relayed packets before RSA decryption, while keying the ledger on `payment_intent_id` catches cross-channel retries that re-encrypt the same logical payment intent over SMS or a Fixed Gateway.
- **Why Redis `SET NX` + PostgreSQL Unique Index?** Redis absorbs concurrent duplicate storms in sub-millisecond memory, while the PostgreSQL unique constraint (`uk_payment_intent_id`) provides durable defense-in-depth if Redis fails over or restarts.
- **Real-world USSD/UPI boundary:** Cross-channel consistency across real UPI and `*99#` USSD requires issuer/NPCI-level shared intent IDs; ResilientPay demonstrates the exact protocol and backend architecture required to make cross-channel failover financially safe.
