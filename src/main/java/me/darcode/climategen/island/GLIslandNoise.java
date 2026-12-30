package me.darcode.climategen.island;

final class GLIslandNoise {

    private static final long X_SALT = 0x9E3779B97F4A7C15L;
    private static final long Z_SALT = 0xC2B2AE3D27D4EB4FL;

    double fbm(
            long seed,
            double x,
            double z,
            int octaves,
            double lacunarity,
            double gain
    ) {
        double amplitude = 1.0;
        double frequency = 1.0;
        double sum = 0.0;
        double weight = 0.0;

        for (int octave = 0; octave < octaves; octave++) {
            sum += noise(seed + octave * 0x632BE59BD9B4E019L, x * frequency, z * frequency) * amplitude;
            weight += amplitude;
            frequency *= lacunarity;
            amplitude *= gain;
        }

        return weight == 0.0 ? 0.0 : sum / weight;
    }

    double noise(long seed, double x, double z) {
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
        double top = lerp(n00, n10, u);
        double bottom = lerp(n01, n11, u);
        return clamp(lerp(top, bottom, v) * 1.41421356237, -1.0, 1.0);
    }

    double unit(long seed, int index) {
        long value = mix(seed ^ ((long) index * 0xD6E8FEB86659FD93L));
        return (value >>> 11) * 0x1.0p-53;
    }

    private double gradientDot(long seed, int x, int z, double dx, double dz) {
        long hash = mix(seed ^ (x * X_SALT) ^ (z * Z_SALT));
        int gradient = (int) (hash & 7L);

        return switch (gradient) {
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

    private long mix(long value) {
        value ^= value >>> 30;
        value *= 0xBF58476D1CE4E5B9L;
        value ^= value >>> 27;
        value *= 0x94D049BB133111EBL;
        return value ^ (value >>> 31);
    }

    private int fastFloor(double value) {
        int integer = (int) value;
        return value < integer ? integer - 1 : integer;
    }

    private double fade(double value) {
        return value * value * value * (value * (value * 6.0 - 15.0) + 10.0);
    }

    private double lerp(double from, double to, double factor) {
        return from + (to - from) * factor;
    }

    private double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
