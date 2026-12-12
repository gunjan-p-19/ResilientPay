package com.resilientpay.routing;

import com.resilientpay.model.ChannelType;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

/**
 * Network-Aware Adaptive Routing Engine.
 * Combines a logistic delivery-probability model with multi-criteria utility scoring
 * across Direct HTTPS, Fixed BLE/Wi-Fi Gateways, SMS/USSD, and DTN Mobile Mesh.
 */
@Service
public class AdaptiveRoutingEngine {

    public record ChannelScore(ChannelType channel, int score, String reason) {}
    public record RoutingDecision(
        ChannelType primaryChannel,
        ChannelType hedgedFallback,
        double predictedHttpsDeliveryProb,
        boolean hedgedDispatchRecommended,
        List<ChannelScore> rankedChannels
    ) {}

    public RoutingDecision evaluate(NetworkTelemetry t) {
        double z = 3.6
            - 0.0022 * t.latencyMs()
            - 0.075 * t.packetLossPct()
            - 0.006 * t.jitterMs()
            + 0.022 * t.signalStrengthPct()
            - 0.06 * t.mobilitySpeedMs()
            - 0.35 * Math.min(5, t.recentTimeouts())
            - (t.networkPartitioned() ? 10.0 : 0.0);

        double httpsProb = 1.0 / (1.0 + Math.exp(-z));

        int httpsScore = t.networkPartitioned()
            ? 0
            : clamp((int) Math.round(httpsProb * 100.0 - (t.latencyMs() > 1200 ? 15 : 0)), 0, 100);

        boolean smsAvailable = t.signalStrengthPct() >= 15.0;
        int smsScore = smsAvailable
            ? clamp((int) Math.round(55.0 + t.signalStrengthPct() * 0.35 - t.packetLossPct() * 0.25), 10, 92)
            : 0;

        int gwScore = clamp((int) Math.round(78.0 - t.mobilitySpeedMs() * 0.8), 25, 95);
        int dtnScore = clamp((int) Math.round(62.0 + (t.mobilitySpeedMs() > 5.0 ? 8 : 0) - (t.bridgeFailure() ? 18 : 0)), 20, 82);

        List<ChannelScore> ranked = List.of(
            new ChannelScore(ChannelType.HTTPS, httpsScore, t.networkPartitioned() ? "Partitioned" : "Direct low-latency path"),
            new ChannelScore(ChannelType.GATEWAY, gwScore, "Stationary wired merchant uplink"),
            new ChannelScore(ChannelType.SMS_USSD, smsScore, smsAvailable ? "Cellular fallback (160B frames)" : "No cellular signal"),
            new ChannelScore(ChannelType.DTN_MESH, dtnScore, "Zero-infrastructure store-carry-forward")
        ).stream().sorted(Comparator.comparingInt(ChannelScore::score).reversed()).toList();

        ChannelType primary = ranked.get(0).channel();
        ChannelType fallback = ranked.get(1).channel();
        boolean hedged = httpsProb < 0.65 || t.packetLossPct() >= 20.0;

        return new RoutingDecision(primary, fallback, httpsProb, hedged, ranked);
    }

    private int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }
}
