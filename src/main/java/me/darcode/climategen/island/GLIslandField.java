package me.darcode.climategen.island;

import me.darcode.climategen.world.GLWorldGenSettings;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class GLIslandField {

    private static final double COAST_HALF_WIDTH = 32.0 * GLWorldGenSettings.HORIZONTAL_SCALE;

    /*
     * Superellipse:
     * power = 2 -> circle
     * higher values -> increasingly square shape
     *
     * 3.0 gives a clearly readable, but still rounded square.
     */
    private static final double SQUIRCLE_POWER = 3.0;
    private static final double PROFILE_SCALE =
            GLWorldGenSettings.ISLAND_MAX_RADIUS / 1660.0;
    private static final double BASE_HALF_SIZE = 1570.0 * PROFILE_SCALE;

    private static final double MIN_PROFILE_RADIUS = 1245.0 * PROFILE_SCALE;

    private static final double MACRO_FREQUENCY = 1.30;
    private static final double LARGE_FREQUENCY = 2.60;
    private static final double MEDIUM_FREQUENCY = 5.50;

    private static final double MACRO_STRENGTH = 240.0 * PROFILE_SCALE;
    private static final double LARGE_STRENGTH = 125.0 * PROFILE_SCALE;
    private static final double MEDIUM_STRENGTH = 42.0 * PROFILE_SCALE;
    private static final double MAX_DEFORMATION = 240.0 * PROFILE_SCALE;

    private static final long MACRO_SALT = 0x2E91A4C87BD5603FL;
    private static final long LARGE_SALT = 0x62C741F4B829D1A3L;
    private static final long MEDIUM_SALT = 0xA83D9C5E1B7426F0L;
    private static final long FEATURE_SALT = 0x41C8D76AE2059B3FL;

    private final GLIslandNoise noise = new GLIslandNoise();
    private final ConcurrentMap<Long, GLIslandProfile> profiles =
            new ConcurrentHashMap<>();

    public GLIslandSample sample(long seed, double x, double z) {
        double distance = Math.hypot(x, z);

        if (Math.abs(x) > GLWorldGenSettings.WORLD_RADIUS
                || Math.abs(z) > GLWorldGenSettings.WORLD_RADIUS) {
            return new GLIslandSample(
                    distance,
                    Double.NEGATIVE_INFINITY,
                    0.0,
                    GLIslandZone.OUTSIDE_WORLD
            );
        }

        double signedDistance = profiles
                .computeIfAbsent(seed, this::createProfile)
                .signedDistance(x, z);

        double landFactor = smoothstep(
                -COAST_HALF_WIDTH,
                COAST_HALF_WIDTH,
                signedDistance
        );

        GLIslandZone zone;
        if (signedDistance > COAST_HALF_WIDTH) {
            zone = GLIslandZone.LAND;
        } else if (signedDistance >= -COAST_HALF_WIDTH) {
            zone = GLIslandZone.COAST;
        } else {
            zone = GLIslandZone.OCEAN;
        }

        return new GLIslandSample(
                distance,
                signedDistance,
                landFactor,
                zone
        );
    }

    public void prewarm(long seed) {
        profiles.computeIfAbsent(seed, this::createProfile);
    }

    private GLIslandProfile createProfile(long seed) {
        double[] radii = new double[GLIslandProfile.SAMPLE_COUNT];
        CoastFeatures features = createCoastFeatures(seed ^ FEATURE_SALT);

        for (int index = 0; index < radii.length; index++) {
            double angle = -Math.PI
                    + Math.TAU * index / radii.length;

            double baseRadius = squircleRadius(angle);
            double deformation = coastNoise(seed, angle)
                    + coastFeatureOffset(features, angle);

            radii[index] = boundedRadius(
                    baseRadius,
                    clamp(deformation, -MAX_DEFORMATION, MAX_DEFORMATION),
                    angle
            );
        }

        return new GLIslandProfile(radii);
    }

    private double squircleRadius(double angle) {
        double cos = Math.abs(Math.cos(angle));
        double sin = Math.abs(Math.sin(angle));

        double denominator = Math.pow(
                Math.pow(cos, SQUIRCLE_POWER)
                        + Math.pow(sin, SQUIRCLE_POWER),
                1.0 / SQUIRCLE_POWER
        );

        return BASE_HALF_SIZE / denominator;
    }

    private double coastNoise(long seed, double angle) {
        double x = Math.cos(angle);
        double z = Math.sin(angle);

        double macro = noise.fbm(
                seed ^ MACRO_SALT,
                x * MACRO_FREQUENCY,
                z * MACRO_FREQUENCY,
                3,
                2.0,
                0.50
        );

        double large = noise.fbm(
                seed ^ LARGE_SALT,
                x * LARGE_FREQUENCY,
                z * LARGE_FREQUENCY,
                3,
                2.0,
                0.50
        );

        double medium = noise.fbm(
                seed ^ MEDIUM_SALT,
                x * MEDIUM_FREQUENCY,
                z * MEDIUM_FREQUENCY,
                2,
                2.0,
                0.45
        );

        return macro * MACRO_STRENGTH
                + large * LARGE_STRENGTH
                + medium * MEDIUM_STRENGTH;
    }

    private CoastFeatures createCoastFeatures(long seed) {
        int count = 3;
        double sector = Math.TAU / count;
        double phase = noise.unit(seed, 0) * Math.TAU;

        AngularFeature[] bays = new AngularFeature[count];
        AngularFeature[] capes = new AngularFeature[count];

        for (int index = 0; index < count; index++) {
            int offset = 10 + index * 10;
            double sectorAngle = phase + index * sector;

            double bayAngle = sectorAngle
                    + (noise.unit(seed, offset) - 0.5)
                    * sector
                    * 0.35;

            bays[index] = new AngularFeature(
                    normalizeAngle(bayAngle),
                    lerp(
                            0.26,
                            0.44,
                            noise.unit(seed, offset + 1)
                    ),
                    -lerp(
                            82.0 * PROFILE_SCALE,
                            156.0 * PROFILE_SCALE,
                            noise.unit(seed, offset + 2)
                    )
            );

            double capeAngle = sectorAngle
                    + sector
                    * lerp(
                            0.40,
                            0.60,
                            noise.unit(seed, offset + 3)
                    );

            capes[index] = new AngularFeature(
                    normalizeAngle(capeAngle),
                    lerp(
                            0.20,
                            0.36,
                            noise.unit(seed, offset + 4)
                    ),
                    lerp(
                            64.0 * PROFILE_SCALE,
                            128.0 * PROFILE_SCALE,
                            noise.unit(seed, offset + 5)
                    )
            );
        }

        return new CoastFeatures(bays, capes);
    }

    private double coastFeatureOffset(
            CoastFeatures features,
            double angle
    ) {
        double offset = 0.0;

        for (AngularFeature bay : features.bays()) {
            offset += angularInfluence(bay, angle);
        }

        for (AngularFeature cape : features.capes()) {
            offset += angularInfluence(cape, angle);
        }

        return offset;
    }

    private double angularInfluence(
            AngularFeature feature,
            double angle
    ) {
        double delta = shortestAngleDistance(
                angle,
                feature.angle()
        );

        double normalized = delta / feature.angularWidth();

        return feature.strength()
                * Math.exp(-0.5 * normalized * normalized);
    }

    /*
     * Positive deformations are softly compressed near the global max radius.
     * This prevents a hard circular clipping arc at the corners.
     *
     * Inward bays are allowed much more freely, which gives a strongly
     * irregular coastline without destroying the rounded-square silhouette.
     */
    private double boundedRadius(
            double baseRadius,
            double deformation,
            double angle
    ) {
        double maxProfileRadius = maxProfileRadius(angle);

        if (deformation <= 0.0) {
            return Math.min(
                    maxProfileRadius,
                    Math.max(
                            MIN_PROFILE_RADIUS,
                            baseRadius + deformation
                    )
            );
        }

        double headroom = Math.max(
                1.0,
                maxProfileRadius - baseRadius
        );

        double compressed = headroom
                * Math.tanh(deformation / headroom);

        return Math.min(
                maxProfileRadius,
                baseRadius + compressed
        );
    }

    private double maxProfileRadius(double angle) {
        double axisFactor = Math.max(
                Math.abs(Math.cos(angle)),
                Math.abs(Math.sin(angle))
        );

        return GLWorldGenSettings.ISLAND_MAX_RADIUS / axisFactor;
    }

    private double shortestAngleDistance(
            double first,
            double second
    ) {
        double delta = normalizeAngle(first - second);

        if (delta > Math.PI) {
            delta -= Math.TAU;
        }

        return delta;
    }

    private double normalizeAngle(double angle) {
        double normalized = angle % Math.TAU;
        return normalized < 0.0
                ? normalized + Math.TAU
                : normalized;
    }

    private double smoothstep(
            double edge0,
            double edge1,
            double value
    ) {
        double t = clamp(
                (value - edge0) / (edge1 - edge0),
                0.0,
                1.0
        );

        return t * t * (3.0 - 2.0 * t);
    }

    private double lerp(
            double from,
            double to,
            double value
    ) {
        return from + (to - from) * value;
    }

    private double clamp(
            double value,
            double min,
            double max
    ) {
        return Math.max(min, Math.min(max, value));
    }

    private record AngularFeature(
            double angle,
            double angularWidth,
            double strength
    ) {
    }

    private record CoastFeatures(
            AngularFeature[] bays,
            AngularFeature[] capes
    ) {
    }
}
