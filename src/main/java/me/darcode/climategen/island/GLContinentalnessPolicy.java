package me.darcode.climategen.island;

import me.darcode.climategen.world.GLWorldGenSettings;

public final class GLContinentalnessPolicy {

    public static final double FULL_INLAND_DISTANCE = 96.0 * GLWorldGenSettings.HORIZONTAL_SCALE;
    public static final double COAST_TRANSITION_DISTANCE = 32.0 * GLWorldGenSettings.HORIZONTAL_SCALE;

    private static final double INLAND_MIN_CONTINENTALNESS = -0.10;
    private static final double COAST_MIN_CONTINENTALNESS = -0.18;
    private static final double FORCED_OCEAN_MAX_CONTINENTALNESS = -0.20;

    private GLContinentalnessPolicy() {
    }

    public static double apply(
            double vanilla,
            double signedCoastDistance
    ) {
        if (signedCoastDistance >= 0.0) {
            /*
             * Inside the single island contour:
             * - raise only ocean continentalness
             * - keep existing vanilla hills/mountains untouched
             * - progressively constrain high continentalness near the edge
             *   so Minecraft can build its normal coast terrain
             */
            double result = Math.max(
                    vanilla,
                    continentalnessFloor(signedCoastDistance)
            );

            if (signedCoastDistance < FULL_INLAND_DISTANCE) {
                result = Math.min(
                        result,
                        inlandCoastCeiling(signedCoastDistance)
                );
            }

            return result;
        }

        /*
         * Outside the island we only force the sample into vanilla ocean
         * continentalness. Ocean depth must not depend on distance to our
         * coastline because that creates visible concentric rings.
         *
         * Deeper vanilla values remain untouched, so shallow/deep ocean
         * variation is controlled by vanilla continentalness again.
         */
        return Math.min(vanilla, FORCED_OCEAN_MAX_CONTINENTALNESS);
    }

    public static GLContinentalnessZone previewZone(
            GLIslandSample sample
    ) {
        if (sample.zone() == GLIslandZone.OUTSIDE_WORLD) {
            return GLContinentalnessZone.OUTSIDE_WORLD;
        }

        double distance = sample.signedCoastDistance();

        if (distance >= FULL_INLAND_DISTANCE) {
            return GLContinentalnessZone.GUARANTEED_LAND;
        }

        if (distance >= COAST_TRANSITION_DISTANCE) {
            return GLContinentalnessZone.LAND_TRANSITION;
        }

        if (distance >= 0.0) {
            return GLContinentalnessZone.VANILLA_COAST;
        }

        return GLContinentalnessZone.FORCED_OCEAN;
    }

    private static double continentalnessFloor(
            double signedDistance
    ) {
        if (signedDistance >= FULL_INLAND_DISTANCE) {
            return INLAND_MIN_CONTINENTALNESS;
        }

        if (signedDistance >= COAST_TRANSITION_DISTANCE) {
            return interpolate(
                    signedDistance,
                    COAST_TRANSITION_DISTANCE,
                    FULL_INLAND_DISTANCE,
                    COAST_MIN_CONTINENTALNESS,
                    INLAND_MIN_CONTINENTALNESS
            );
        }

        return COAST_MIN_CONTINENTALNESS;
    }

    private static double inlandCoastCeiling(
            double signedDistance
    ) {
        if (signedDistance >= FULL_INLAND_DISTANCE) {
            return 1.0;
        }

        if (signedDistance >= COAST_TRANSITION_DISTANCE) {
            return interpolate(
                    signedDistance,
                    COAST_TRANSITION_DISTANCE,
                    FULL_INLAND_DISTANCE,
                    -0.02,
                    1.0
            );
        }

        return interpolate(
                signedDistance,
                0.0,
                COAST_TRANSITION_DISTANCE,
                -0.14,
                -0.02
        );
    }

    private static double interpolate(
            double value,
            double min,
            double max,
            double from,
            double to
    ) {
        double t = (value - min) / (max - min);
        t = Math.max(0.0, Math.min(1.0, t));
        t = t * t * (3.0 - 2.0 * t);

        return from + (to - from) * t;
    }
}
