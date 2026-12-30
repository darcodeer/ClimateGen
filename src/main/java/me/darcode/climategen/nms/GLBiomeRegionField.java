package me.darcode.climategen.nms;

public final class GLBiomeRegionField {

    public static final int MACRO_REGION_SIZE = 800;
    public static final int SUB_REGION_SIZE = 225;

    private static final double MACRO_REGION_JITTER = 0.125;
    private static final double SUB_REGION_JITTER = 0.17;

    private static final double MACRO_WARP_SCALE = 0.00072;
    private static final double MACRO_WARP_STRENGTH = 230.0;

    private static final double SUB_WARP_SCALE = 0.00185;
    private static final double SUB_WARP_STRENGTH = 85.0;

    private static final double CLIMATE_WARP_SCALE = 0.00078;
    private static final double CLIMATE_DETAIL_SCALE = 0.00155;

    private static final long MACRO_GEOMETRY_SALT = 0x4E4D7E12F4D8C91BL;
    private static final long SUB_GEOMETRY_SALT = 0x1C69B3F74AC4AE35L;

    private static final long MACRO_WARP_X_SALT = 0x3F84D5B5B5470917L;
    private static final long MACRO_WARP_Z_SALT = 0xA27D4EB2F165667CL;
    private static final long SUB_WARP_X_SALT = 0x9DDFEA08EB382D69L;
    private static final long SUB_WARP_Z_SALT = 0xC6BC279692B5CC83L;

    private static final long TEMPERATURE_WARP_SALT = 0xD1B54A32D192ED03L;
    private static final long HUMIDITY_WARP_SALT = 0x94D049BB133111EBL;
    private static final long TEMPERATURE_DETAIL_SALT = 0x369DEA0F31A53F85L;
    private static final long HUMIDITY_DETAIL_SALT = 0xDB4F0B9175AE2165L;

    public Hierarchy sample(
            long seed,
            int blockX,
            int blockZ
    ) {
        double macroWarpX = fbm(
                seed ^ MACRO_WARP_X_SALT,
                blockX * MACRO_WARP_SCALE,
                blockZ * MACRO_WARP_SCALE,
                3
        ) * MACRO_WARP_STRENGTH;

        double macroWarpZ = fbm(
                seed ^ MACRO_WARP_Z_SALT,
                blockX * MACRO_WARP_SCALE,
                blockZ * MACRO_WARP_SCALE,
                3
        ) * MACRO_WARP_STRENGTH;

        Cell macro = voronoi(
                seed,
                blockX + macroWarpX,
                blockZ + macroWarpZ,
                MACRO_REGION_SIZE,
                MACRO_REGION_JITTER,
                MACRO_GEOMETRY_SALT
        );

        double subWarpX = macroWarpX * 0.30 + fbm(
                seed ^ SUB_WARP_X_SALT,
                blockX * SUB_WARP_SCALE,
                blockZ * SUB_WARP_SCALE,
                2
        ) * SUB_WARP_STRENGTH;

        double subWarpZ = macroWarpZ * 0.30 + fbm(
                seed ^ SUB_WARP_Z_SALT,
                blockX * SUB_WARP_SCALE,
                blockZ * SUB_WARP_SCALE,
                2
        ) * SUB_WARP_STRENGTH;

        Cell sub = voronoi(
                seed,
                blockX + subWarpX,
                blockZ + subWarpZ,
                SUB_REGION_SIZE,
                SUB_REGION_JITTER,
                SUB_GEOMETRY_SALT
        );

        return new Hierarchy(
                macro.seed(),
                sub.seed(),
                macro.boundaryMargin(),
                sub.boundaryMargin()
        );
    }

    public ClimateWarp climateWarp(
            long seed,
            int blockX,
            int blockZ
    ) {
        double temperature = clamp(
                fbm(
                        seed ^ TEMPERATURE_WARP_SALT,
                        blockX * CLIMATE_WARP_SCALE,
                        blockZ * CLIMATE_WARP_SCALE,
                        3
                ) * 0.78
                        + fbm(
                        seed ^ TEMPERATURE_DETAIL_SALT,
                        blockX * CLIMATE_DETAIL_SCALE,
                        blockZ * CLIMATE_DETAIL_SCALE,
                        2
                ) * 0.22,
                -1.0,
                1.0
        );

        double humidity = clamp(
                fbm(
                        seed ^ HUMIDITY_WARP_SALT,
                        blockX * CLIMATE_WARP_SCALE,
                        blockZ * CLIMATE_WARP_SCALE,
                        3
                ) * 0.78
                        + fbm(
                        seed ^ HUMIDITY_DETAIL_SALT,
                        blockX * CLIMATE_DETAIL_SCALE,
                        blockZ * CLIMATE_DETAIL_SCALE,
                        2
                ) * 0.22,
                -1.0,
                1.0
        );

        return new ClimateWarp(temperature, humidity);
    }

    public Cell wetland(
            long seed,
            int blockX,
            int blockZ,
            int regionSize,
            double jitter,
            long salt
    ) {
        double warpScale = 1.0 / (regionSize * 2.6);
        double warpStrength = regionSize * 0.24;

        double warpX = fbm(
                seed ^ salt ^ SUB_WARP_X_SALT,
                blockX * warpScale,
                blockZ * warpScale,
                2
        ) * warpStrength;

        double warpZ = fbm(
                seed ^ salt ^ SUB_WARP_Z_SALT,
                blockX * warpScale,
                blockZ * warpScale,
                2
        ) * warpStrength;

        return voronoi(
                seed,
                blockX + warpX,
                blockZ + warpZ,
                regionSize,
                jitter,
                salt
        );
    }

    private Cell voronoi(
            long seed,
            double x,
            double z,
            int regionSize,
            double jitter,
            long salt
    ) {
        int baseCellX = floorDiv(x, regionSize);
        int baseCellZ = floorDiv(z, regionSize);

        double bestDistance = Double.POSITIVE_INFINITY;
        double secondDistance = Double.POSITIVE_INFINITY;
        long bestSeed = 0L;

        for (int offsetX = -1; offsetX <= 1; offsetX++) {
            for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
                int cellX = baseCellX + offsetX;
                int cellZ = baseCellZ + offsetZ;

                long cellSeed = cellSeed(
                        seed,
                        cellX,
                        cellZ,
                        salt
                );

                double jitterX = (
                        unit(cellSeed ^ 0x6A09E667F3BCC909L) - 0.5
                ) * 2.0 * jitter * regionSize;

                double jitterZ = (
                        unit(cellSeed ^ 0xBB67AE8584CAA73BL) - 0.5
                ) * 2.0 * jitter * regionSize;

                double centerX = (cellX + 0.5) * regionSize + jitterX;
                double centerZ = (cellZ + 0.5) * regionSize + jitterZ;

                double dx = x - centerX;
                double dz = z - centerZ;
                double distance = dx * dx + dz * dz;

                if (distance < bestDistance) {
                    secondDistance = bestDistance;
                    bestDistance = distance;
                    bestSeed = cellSeed;
                } else if (distance < secondDistance) {
                    secondDistance = distance;
                }
            }
        }

        double boundaryMargin = Double.isFinite(secondDistance)
                ? Math.sqrt(secondDistance) - Math.sqrt(bestDistance)
                : Double.POSITIVE_INFINITY;

        return new Cell(bestSeed, boundaryMargin);
    }

    private double fbm(
            long seed,
            double x,
            double z,
            int octaves
    ) {
        double amplitude = 1.0;
        double frequency = 1.0;
        double sum = 0.0;
        double weight = 0.0;

        for (int octave = 0; octave < octaves; octave++) {
            sum += noise(
                    seed + octave * 0x632BE59BD9B4E019L,
                    x * frequency,
                    z * frequency
            ) * amplitude;

            weight += amplitude;
            frequency *= 2.0;
            amplitude *= 0.5;
        }

        return weight == 0.0 ? 0.0 : sum / weight;
    }

    private double noise(
            long seed,
            double x,
            double z
    ) {
        int x0 = fastFloor(x);
        int z0 = fastFloor(z);
        int x1 = x0 + 1;
        int z1 = z0 + 1;

        double localX = x - x0;
        double localZ = z - z0;

        double n00 = gradientDot(seed, x0, z0, localX, localZ);
        double n10 = gradientDot(seed, x1, z0, localX - 1.0, localZ);
        double n01 = gradientDot(seed, x0, z1, localX, localZ - 1.0);
        double n11 = gradientDot(seed, x1, z1, localX - 1.0, localZ - 1.0);

        double u = fade(localX);
        double v = fade(localZ);

        return clamp(
                lerp(
                        lerp(n00, n10, u),
                        lerp(n01, n11, u),
                        v
                ) * 1.41421356237,
                -1.0,
                1.0
        );
    }

    private double gradientDot(
            long seed,
            int x,
            int z,
            double dx,
            double dz
    ) {
        long hash = mix64(
                seed
                        ^ ((long) x * 0x9E3779B97F4A7C15L)
                        ^ ((long) z * 0xC2B2AE3D27D4EB4FL)
        );

        return switch ((int) (hash & 7L)) {
            case 0 -> dx + dz;
            case 1 -> dx - dz;
            case 2 -> -dx + dz;
            case 3 -> -dx - dz;
            case 4 -> dx;
            case 5 -> -dx;
            case 6 -> dz;
            default -> -dz;
        };
    }

    private long cellSeed(
            long seed,
            int cellX,
            int cellZ,
            long salt
    ) {
        return mix64(
                seed
                        ^ salt
                        ^ ((long) cellX * 0x9E3779B97F4A7C15L)
                        ^ ((long) cellZ * 0xC2B2AE3D27D4EB4FL)
        );
    }

    private int floorDiv(
            double coordinate,
            int regionSize
    ) {
        return (int) Math.floor(coordinate / regionSize);
    }

    private int fastFloor(double value) {
        int integer = (int) value;
        return value < integer ? integer - 1 : integer;
    }

    private double fade(double value) {
        return value * value * value * (value * (value * 6.0 - 15.0) + 10.0);
    }

    private double lerp(
            double from,
            double to,
            double factor
    ) {
        return from + (to - from) * factor;
    }

    private double unit(long value) {
        long mixed = mix64(value);
        return (mixed >>> 11) * 0x1.0p-53;
    }

    private long mix64(long value) {
        value ^= value >>> 30;
        value *= 0xBF58476D1CE4E5B9L;
        value ^= value >>> 27;
        value *= 0x94D049BB133111EBL;
        value ^= value >>> 31;
        return value;
    }

    private double clamp(
            double value,
            double min,
            double max
    ) {
        return Math.max(min, Math.min(max, value));
    }

    public record Hierarchy(
            long macroSeed,
            long subSeed,
            double macroBoundaryMargin,
            double subBoundaryMargin
    ) {
    }

    public record Cell(
            long seed,
            double boundaryMargin
    ) {
    }

    public record ClimateWarp(
            double temperature,
            double humidity
    ) {
    }
}
