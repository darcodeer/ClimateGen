package me.darcode.climategen.terrain;

public final class GLCoastTerrainProfile {

    public static final int SEA_LEVEL = 63;
    public static final int WATER_SURFACE_Y = SEA_LEVEL - 1;

    private static final double VANILLA_TERRAIN_DISTANCE = 224.0;
    private static final double BEACH_INLAND_DISTANCE = 64.0;
    private static final double SHALLOW_OCEAN_DISTANCE = -96.0;
    private static final double DEEP_OCEAN_DISTANCE = -320.0;

    private static final int BEACH_INLAND_HEIGHT = 68;
    private static final int SHORE_GROUND_HEIGHT = 62;
    private static final int SHALLOW_OCEAN_FLOOR = 52;
    private static final int DEEP_OCEAN_FLOOR = 43;
    private static final int OUTER_OCEAN_FLOOR = 39;

    private static final double BEACH_OUTER_DISTANCE = -48.0;
    private static final double BEACH_INNER_DISTANCE = 56.0;
    private static final int BEACH_MIN_Y = 56;
    private static final int BEACH_MAX_Y = 70;

    public boolean shouldReshape(double signedCoastDistance) {
        return signedCoastDistance < VANILLA_TERRAIN_DISTANCE;
    }

    public int targetGroundY(double signedCoastDistance, int vanillaGroundY) {
        if (signedCoastDistance >= VANILLA_TERRAIN_DISTANCE) {
            return vanillaGroundY;
        }

        if (signedCoastDistance >= BEACH_INLAND_DISTANCE) {
            double factor = smoothstep(
                    BEACH_INLAND_DISTANCE,
                    VANILLA_TERRAIN_DISTANCE,
                    signedCoastDistance
            );
            return round(lerp(BEACH_INLAND_HEIGHT, vanillaGroundY, factor));
        }

        if (signedCoastDistance >= 0.0) {
            double factor = smoothstep(0.0, BEACH_INLAND_DISTANCE, signedCoastDistance);
            return round(lerp(SHORE_GROUND_HEIGHT, BEACH_INLAND_HEIGHT, factor));
        }

        if (signedCoastDistance >= SHALLOW_OCEAN_DISTANCE) {
            double factor = smoothstep(
                    SHALLOW_OCEAN_DISTANCE,
                    0.0,
                    signedCoastDistance
            );
            return round(lerp(SHALLOW_OCEAN_FLOOR, SHORE_GROUND_HEIGHT, factor));
        }

        if (signedCoastDistance >= DEEP_OCEAN_DISTANCE) {
            double factor = smoothstep(
                    DEEP_OCEAN_DISTANCE,
                    SHALLOW_OCEAN_DISTANCE,
                    signedCoastDistance
            );
            int profileFloor = round(lerp(DEEP_OCEAN_FLOOR, SHALLOW_OCEAN_FLOOR, factor));
            return preserveVanillaDepressions(profileFloor, vanillaGroundY, 5);
        }

        double outerFactor = clamp(
                (-signedCoastDistance - -DEEP_OCEAN_DISTANCE) / 220.0,
                0.0,
                1.0
        );
        int profileFloor = round(lerp(DEEP_OCEAN_FLOOR, OUTER_OCEAN_FLOOR, outerFactor));
        return preserveVanillaDepressions(profileFloor, vanillaGroundY, 7);
    }

    public boolean shouldUseBeachSurface(double signedCoastDistance, int groundY) {
        return signedCoastDistance >= BEACH_OUTER_DISTANCE
                && signedCoastDistance <= BEACH_INNER_DISTANCE
                && groundY >= BEACH_MIN_Y
                && groundY <= BEACH_MAX_Y;
    }

    private int preserveVanillaDepressions(int profileFloor, int vanillaGroundY, int maxExtraDepth) {
        int lowestAllowed = profileFloor - maxExtraDepth;
        return Math.max(lowestAllowed, Math.min(profileFloor, vanillaGroundY));
    }

    private double smoothstep(double edge0, double edge1, double value) {
        double factor = clamp((value - edge0) / (edge1 - edge0), 0.0, 1.0);
        return factor * factor * (3.0 - 2.0 * factor);
    }

    private double lerp(double from, double to, double factor) {
        return from + (to - from) * factor;
    }

    private int round(double value) {
        return (int) Math.round(value);
    }

    private double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
