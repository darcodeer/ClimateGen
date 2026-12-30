package me.darcode.climategen.island;

import me.darcode.climategen.world.GLWorldGenSettings;

/**
 * Пользовательское поле температуры.
 *
 * Биомы здесь не выбираются и не фильтруются.
 * Vanilla MultiNoise получает нашу temperature axis, а humidity/vegetation
 * остаётся полностью vanilla и зависит от seed.
 *
 * Температурный градиент идёт с севера на юг и плавно искривляется 2D noise.
 * Дополнительно пространственно расширены vanilla transition bands, чтобы
 * между экстремально холодной, умеренной и экстремально жаркой зонами были
 * широкие промежуточные температурные коридоры.
 */
public final class GLClimateField {

    private static final long TEMPERATURE_WARP_X_SALT = 0x4A6F7921B7D03C15L;
    private static final long TEMPERATURE_WARP_Z_SALT = 0x7E11C29A53F8D6B1L;
    private static final long HUMIDITY_WARP_X_SALT = 0x31D7A8C4526F09E3L;
    private static final long HUMIDITY_WARP_Z_SALT = 0x6B28E1934FD70AC5L;
    private static final long TEMPERATURE_DETAIL_SALT = 0x15AC73D9E84B261FL;
    private static final long HUMIDITY_DETAIL_SALT = 0x58E2B149C637AD05L;

    private static final double CLIMATE_RADIUS =
            GLWorldGenSettings.ISLAND_MAX_RADIUS;

    private static final double WARP_SCALE = 1.0 / (1450.0 * GLWorldGenSettings.HORIZONTAL_SCALE);
    private static final double DETAIL_SCALE = 1.0 / (760.0 * GLWorldGenSettings.HORIZONTAL_SCALE);
    private static final double WARP_STRENGTH_BLOCKS = 430.0 * GLWorldGenSettings.HORIZONTAL_SCALE;
    private static final double DETAIL_STRENGTH = 0.11;

    /*
     * Пространственные границы температурных диапазонов.
     *
     * Доли по оси север-юг:
     * - T0: 24%
     * - T1: 13%
     * - T2: 26%
     * - T3: 13%
     * - T4: 24%
     *
     * Для почти круглого острова это соответствует примерно
     * 18.5 / 15.2 / 32.7 / 15.2 / 18.5% площади суши.
     */
    private static final double RAW_FROZEN_END = -0.52;
    private static final double RAW_COOL_END = -0.26;
    private static final double RAW_TEMPERATE_END = 0.26;
    private static final double RAW_WARM_END = 0.52;

    /*
     * Vanilla Overworld temperature thresholds из OverworldBiomeBuilder.
     */
    private static final double VANILLA_FROZEN_END = GLTemperatureBand.FROZEN_END;
    private static final double VANILLA_COOL_END = GLTemperatureBand.COOL_END;
    private static final double VANILLA_TEMPERATE_END = GLTemperatureBand.TEMPERATE_END;
    private static final double VANILLA_WARM_END = GLTemperatureBand.WARM_END;

    private final GLIslandNoise noise = new GLIslandNoise();

    /**
     * Горячий runtime-путь worldgen: вычисляет только нашу temperature axis.
     */
    public double temperature(
            long seed,
            double x,
            double z
    ) {
        double temperatureWarpX = warp(
                seed ^ TEMPERATURE_WARP_X_SALT,
                x,
                z
        );
        double temperatureWarpZ = warp(
                seed ^ TEMPERATURE_WARP_Z_SALT,
                x,
                z
        );

        double temperatureX = x + temperatureWarpX * WARP_STRENGTH_BLOCKS;
        double temperatureZ = z + temperatureWarpZ * WARP_STRENGTH_BLOCKS;

        double temperatureGradient =
                (temperatureZ - GLWorldGenSettings.CENTER_Z) / CLIMATE_RADIUS;

        double temperatureDetail = noise.fbm(
                seed ^ TEMPERATURE_DETAIL_SALT,
                temperatureX * DETAIL_SCALE,
                temperatureZ * DETAIL_SCALE,
                3,
                2.0,
                0.5
        ) * DETAIL_STRENGTH;

        double rawTemperature = clamp(
                temperatureGradient + temperatureDetail,
                -1.0,
                1.0
        );

        return remapTemperature(rawTemperature);
    }

    /**
     * Оставлено только для debug/совместимости старых preview-классов.
     * Runtime NoiseRouter эту влажность не использует.
     */
    public double humidity(
            long seed,
            double x,
            double z
    ) {
        double humidityWarpX = warp(
                seed ^ HUMIDITY_WARP_X_SALT,
                x,
                z
        );
        double humidityWarpZ = warp(
                seed ^ HUMIDITY_WARP_Z_SALT,
                x,
                z
        );

        double humidityX = x + humidityWarpX * WARP_STRENGTH_BLOCKS;
        double humidityZ = z + humidityWarpZ * WARP_STRENGTH_BLOCKS;

        double humidityGradient =
                (humidityX - GLWorldGenSettings.CENTER_X) / CLIMATE_RADIUS;

        double humidityDetail = noise.fbm(
                seed ^ HUMIDITY_DETAIL_SALT,
                humidityX * DETAIL_SCALE,
                humidityZ * DETAIL_SCALE,
                3,
                2.0,
                0.5
        ) * DETAIL_STRENGTH;

        return clamp(
                humidityGradient + humidityDetail,
                -1.0,
                1.0
        );
    }

    public GLClimateSample sample(
            long seed,
            double x,
            double z
    ) {
        double vanillaTemperature = temperature(seed, x, z);
        double vanillaHumidity = humidity(seed, x, z);

        return new GLClimateSample(
                toNormalized(vanillaTemperature),
                toNormalized(vanillaHumidity),
                vanillaTemperature,
                vanillaHumidity
        );
    }

    /**
     * Непрерывно переводит нашу пространственную шкалу в vanilla temperature.
     * Никаких климатических клеток или дискретизации здесь нет.
     */
    private double remapTemperature(double value) {
        if (value <= RAW_FROZEN_END) {
            return map(
                    value,
                    -1.0,
                    RAW_FROZEN_END,
                    -1.0,
                    VANILLA_FROZEN_END
            );
        }

        if (value <= RAW_COOL_END) {
            return map(
                    value,
                    RAW_FROZEN_END,
                    RAW_COOL_END,
                    VANILLA_FROZEN_END,
                    VANILLA_COOL_END
            );
        }

        if (value <= RAW_TEMPERATE_END) {
            return map(
                    value,
                    RAW_COOL_END,
                    RAW_TEMPERATE_END,
                    VANILLA_COOL_END,
                    VANILLA_TEMPERATE_END
            );
        }

        if (value <= RAW_WARM_END) {
            return map(
                    value,
                    RAW_TEMPERATE_END,
                    RAW_WARM_END,
                    VANILLA_TEMPERATE_END,
                    VANILLA_WARM_END
            );
        }

        return map(
                value,
                RAW_WARM_END,
                1.0,
                VANILLA_WARM_END,
                1.0
        );
    }

    private double map(
            double value,
            double sourceMin,
            double sourceMax,
            double targetMin,
            double targetMax
    ) {
        double progress = (value - sourceMin) / (sourceMax - sourceMin);
        return targetMin + progress * (targetMax - targetMin);
    }

    private double warp(
            long seed,
            double x,
            double z
    ) {
        return noise.fbm(
                seed,
                x * WARP_SCALE,
                z * WARP_SCALE,
                3,
                2.0,
                0.5
        );
    }

    private double toNormalized(double vanillaValue) {
        return (vanillaValue + 1.0) * 0.5;
    }

    private double clamp(
            double value,
            double min,
            double max
    ) {
        return Math.max(min, Math.min(max, value));
    }
}
