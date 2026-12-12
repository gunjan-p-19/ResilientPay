package com.resilientpay.routing;

public record NetworkTelemetry(
    double latencyMs,
    double packetLossPct,
    double jitterMs,
    double signalStrengthPct,
    double mobilitySpeedMs,
    int recentTimeouts,
    boolean networkPartitioned,
    boolean bridgeFailure
) {}
