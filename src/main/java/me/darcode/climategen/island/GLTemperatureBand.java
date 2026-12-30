package me.darcode.climategen.island;

/**
 * Vanilla Overworld temperature bands used by ClimateGen.
 */
public enum GLTemperatureBand {
    T0,
    T1,
    T2,
    T3,
    T4;

    public static final float FROZEN_END = -0.45F;
    public static final float COOL_END = -0.15F;
    public static final float TEMPERATE_END = 0.20F;
    public static final float WARM_END = 0.55F;

    public static GLTemperatureBand fromVanillaTemperature(double temperature) {
        if (temperature < FROZEN_END) {
            return T0;
        }
        if (temperature < COOL_END) {
            return T1;
        }
        if (temperature < TEMPERATE_END) {
            return T2;
        }
        if (temperature < WARM_END) {
            return T3;
        }
        return T4;
    }

    public boolean allowsTrialChambers() {
        return this == T3 || this == T4;
    }

    public boolean allowsLushCaves() {
        return this == T1 || this == T2 || this == T3;
    }
}
