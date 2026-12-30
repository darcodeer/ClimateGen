package me.darcode.climategen.island;

public record GLIslandSample(
        double distanceFromCenter,
        double signedCoastDistance,
        double landFactor,
        GLIslandZone zone
) {
}
