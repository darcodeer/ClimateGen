package me.darcode.climategen.nms;

import com.mojang.datafixers.util.Pair;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import me.darcode.climategen.island.GLTemperatureBand;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Vanilla Overworld MultiNoise с минимальной климатической коррекцией.
 *
 * Все Climate.ParameterPoint остаются vanilla. T0 является строгой снежной
 * зоной, а T1 и T3 получают только точечную климатическую коррекцию.
 *
 * В T0 vanilla уже использует снежные пляжи, замёрзшие реки и океаны,
 * снежные равнины/тайгу и снежные горы. Оставшиеся незаснеженные TAIGA и
 * WINDSWEPT-варианты переводятся в их снежные аналоги с сохранением типа
 * рельефа. Общий STONY_SHORE делится по temperature: в T0 он становится
 * SNOWY_BEACH, вне T0 остаётся STONY_SHORE.
 *
 * T1 не сводится к одной TAIGA: нейтральные FOREST на более грубом
 * vanilla erosion становятся OLD_GROWTH_PINE_TAIGA, на сглаженном - TAIGA.
 * PLAINS остаются переходной TAIGA, а горные MEADOW/CHERRY_GROVE - GROVE.
 *
 * T3 сохраняет все vanilla JUNGLE/SPARSE_JUNGLE/BAMBOO_JUNGLE и исправляет
 * только умеренные вставки. PLAINS становятся SAVANNA, а FOREST распределяются
 * по vanilla humidity: сухие - SAVANNA, средние - SAVANNA_PLATEAU, влажные -
 * SPARSE_JUNGLE.
 *
 * T2 и T4 не переписываются. Vanilla erosion/depth/weirdness и исходные
 * tropical/taiga variants продолжают формировать внутреннее разнообразие.
 */
public final class GLVanillaBiomeSourceFactory {

    private static final float DRY_END = -0.35F;
    private static final float DRYISH_END = -0.10F;
    private static final float NEUTRAL_END = 0.10F;
    private static final float WET_END = 0.30F;

    private static final float OLD_GROWTH_EROSION_END = 0.05F;

    private static final Set<ResourceKey<Biome>> COOL_SLOPE_CONFLICTS = Set.of(
            Biomes.MEADOW,
            Biomes.CHERRY_GROVE
    );

    private GLVanillaBiomeSourceFactory() {
    }

    public static BiomeSource createClimateSeparated(
            HolderLookup.RegistryLookup<Biome> biomeLookup
    ) {
        Climate.ParameterList<ResourceKey<Biome>> vanillaParameters =
                MultiNoiseBiomeSourceParameterList.knownPresets().get(
                        MultiNoiseBiomeSourceParameterList.Preset.OVERWORLD
                );

        if (vanillaParameters == null) {
            throw new IllegalStateException(
                    "Не найдена vanilla Overworld biome parameter list"
            );
        }

        List<Pair<Climate.ParameterPoint, Holder<Biome>>> result =
                new ArrayList<>(vanillaParameters.values().size());

        for (Pair<Climate.ParameterPoint, ResourceKey<Biome>> entry
                : vanillaParameters.values()) {
            ResourceKey<Biome> original = entry.getSecond();

            if (original.equals(Biomes.MUSHROOM_FIELDS)) {
                continue;
            }

            Climate.ParameterPoint point = entry.getFirst();

            if (original.equals(Biomes.STONY_SHORE)) {
                addStonyShoreSplit(result, biomeLookup, point);
                continue;
            }

            ResourceKey<Biome> selected = correctTransitionBiome(
                    original,
                    point
            );

            result.add(
                    Pair.of(
                            point,
                            biomeLookup.getOrThrow(selected)
                    )
            );
        }

        BiomeSource primarySource = MultiNoiseBiomeSource.createFromList(
                new Climate.ParameterList<>(result)
        );

        List<Pair<Climate.ParameterPoint, Holder<Biome>>> noLushCaves = result.stream()
                .filter(entry -> !entry.getSecond().is(Biomes.LUSH_CAVES))
                .toList();

        BiomeSource noLushCavesSource = MultiNoiseBiomeSource.createFromList(
                new Climate.ParameterList<>(noLushCaves)
        );

        return new GLTemperatureRestrictedBiomeSource(
                primarySource,
                noLushCavesSource
        );
    }

    private static void addStonyShoreSplit(
            List<Pair<Climate.ParameterPoint, Holder<Biome>>> result,
            HolderLookup.RegistryLookup<Biome> biomeLookup,
            Climate.ParameterPoint point
    ) {
        result.add(
                Pair.of(
                        withTemperature(
                                point,
                                Climate.Parameter.span(-1.0F, GLTemperatureBand.FROZEN_END)
                        ),
                        biomeLookup.getOrThrow(Biomes.SNOWY_BEACH)
                )
        );
        result.add(
                Pair.of(
                        withTemperature(
                                point,
                                Climate.Parameter.span(GLTemperatureBand.FROZEN_END, 1.0F)
                        ),
                        biomeLookup.getOrThrow(Biomes.STONY_SHORE)
                )
        );
    }

    private static Climate.ParameterPoint withTemperature(
            Climate.ParameterPoint point,
            Climate.Parameter temperature
    ) {
        return new Climate.ParameterPoint(
                temperature,
                point.humidity(),
                point.continentalness(),
                point.erosion(),
                point.depth(),
                point.weirdness(),
                point.offset()
        );
    }

    private static ResourceKey<Biome> correctTransitionBiome(
            ResourceKey<Biome> original,
            Climate.ParameterPoint point
    ) {
        GLTemperatureBand temperatureBand = temperatureBand(point.temperature());

        if (temperatureBand == GLTemperatureBand.T0) {
            return correctFrozenBiome(original);
        }

        if (temperatureBand == GLTemperatureBand.T1) {
            if (COOL_SLOPE_CONFLICTS.contains(original)) {
                return Biomes.GROVE;
            }

            if (original.equals(Biomes.PLAINS)) {
                return Biomes.TAIGA;
            }

            if (original.equals(Biomes.FOREST)) {
                return humidityBand(point.humidity()) == 2
                        && midpoint(point.erosion()) < OLD_GROWTH_EROSION_END
                        ? Biomes.OLD_GROWTH_PINE_TAIGA
                        : Biomes.TAIGA;
            }

            return original;
        }

        if (temperatureBand == GLTemperatureBand.T3) {
            if (original.equals(Biomes.PLAINS)) {
                return Biomes.SAVANNA;
            }

            if (original.equals(Biomes.FOREST)) {
                int humidityBand = humidityBand(point.humidity());

                if (humidityBand >= 3) {
                    return Biomes.SPARSE_JUNGLE;
                }

                if (humidityBand >= 2) {
                    return Biomes.SAVANNA_PLATEAU;
                }

                return Biomes.SAVANNA;
            }
        }

        return original;
    }


    private static ResourceKey<Biome> correctFrozenBiome(
            ResourceKey<Biome> original
    ) {
        if (original.equals(Biomes.TAIGA)) {
            return Biomes.SNOWY_TAIGA;
        }

        if (original.equals(Biomes.WINDSWEPT_FOREST)) {
            return Biomes.GROVE;
        }

        if (original.equals(Biomes.WINDSWEPT_HILLS)
                || original.equals(Biomes.WINDSWEPT_GRAVELLY_HILLS)) {
            return Biomes.SNOWY_SLOPES;
        }

        return original;
    }

    private static GLTemperatureBand temperatureBand(Climate.Parameter parameter) {
        return GLTemperatureBand.fromVanillaTemperature(midpoint(parameter));
    }

    private static int humidityBand(Climate.Parameter parameter) {
        float value = midpoint(parameter);

        if (value < DRY_END) {
            return 0;
        }
        if (value < DRYISH_END) {
            return 1;
        }
        if (value < NEUTRAL_END) {
            return 2;
        }
        if (value < WET_END) {
            return 3;
        }
        return 4;
    }

    private static float midpoint(Climate.Parameter parameter) {
        long midpoint = parameter.min()
                + (parameter.max() - parameter.min()) / 2L;

        return Climate.unquantizeCoord(midpoint);
    }
}
