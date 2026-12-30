package me.darcode.climategen.nms;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class GLBiomeClimateRules {

    public enum TerrainClass {
        LAND,
        WINDSWEPT,
        MOUNTAIN,
        PEAK
    }

    public record Rule(
            int minTemperature,
            int maxTemperature,
            int minHumidity,
            int maxHumidity,
            int baseWeight,
            TerrainClass terrainClass
    ) {
        public boolean allows(int temperatureBand, int humidityBand) {
            return temperatureBand >= minTemperature
                    && temperatureBand <= maxTemperature
                    && humidityBand >= minHumidity
                    && humidityBand <= maxHumidity;
        }
    }

    private static final Map<ResourceKey<Biome>, Rule> RULES = buildRules();

    private static final Set<ResourceKey<Biome>> WINDSWEPT_BIOMES = Set.of(
            Biomes.WINDSWEPT_HILLS,
            Biomes.WINDSWEPT_GRAVELLY_HILLS,
            Biomes.WINDSWEPT_FOREST,
            Biomes.WINDSWEPT_SAVANNA
    );

    private static final Set<ResourceKey<Biome>> MOUNTAIN_BIOMES = Set.of(
            Biomes.MEADOW,
            Biomes.CHERRY_GROVE,
            Biomes.GROVE,
            Biomes.SNOWY_SLOPES
    );

    private static final Set<ResourceKey<Biome>> PEAK_BIOMES = Set.of(
            Biomes.FROZEN_PEAKS,
            Biomes.JAGGED_PEAKS,
            Biomes.STONY_PEAKS
    );

    private GLBiomeClimateRules() {
    }

    public static Rule rule(ResourceKey<Biome> biome) {
        return RULES.get(biome);
    }

    public static boolean isManaged(ResourceKey<Biome> biome) {
        return RULES.containsKey(biome);
    }

    public static boolean climateAllows(
            ResourceKey<Biome> biome,
            int temperatureBand,
            int humidityBand
    ) {
        Rule rule = rule(biome);

        if (rule == null || !rule.allows(temperatureBand, humidityBand)) {
            return false;
        }

        /*
         * T1 - строго заснеженная полоса.
         */
        if (temperatureBand == 1 && !isSnowyClimateBiome(biome)) {
            return false;
        }

        /*
         * T5:
         * H1-H2 -> семейство Badlands
         * H3 -> DESERT + BADLANDS + ERODED_BADLANDS + WOODED_BADLANDS
         * H4-H5 -> DESERT, а SPARSE_JUNGLE допускается только как узкий T- переход
         * уже на уровне GLClimateBiomeMatrix.
         */
        if (temperatureBand == 5) {
            if (humidityBand <= 2) {
                return biome.equals(Biomes.BADLANDS)
                        || biome.equals(Biomes.ERODED_BADLANDS)
                        || biome.equals(Biomes.WOODED_BADLANDS);
            }

            if (humidityBand == 3) {
                return biome.equals(Biomes.DESERT)
                        || biome.equals(Biomes.BADLANDS)
                        || biome.equals(Biomes.ERODED_BADLANDS)
                        || biome.equals(Biomes.WOODED_BADLANDS);
            }

            return biome.equals(Biomes.DESERT);
        }

        /*
         * T4:
         * H1 -> Savanna
         * H2 -> Forest
         * H3 -> Plains / Sparse Jungle
         * H4 -> Jungle / Swamp / Sparse Jungle transition
         * H5 -> Jungle / Bamboo Jungle / Swamp / Mangrove special
         */
        if (temperatureBand == 4) {
            if (humidityBand == 1) {
                return biome.equals(Biomes.SAVANNA)
                        || biome.equals(Biomes.SAVANNA_PLATEAU)
                        || biome.equals(Biomes.WINDSWEPT_SAVANNA);
            }

            if (humidityBand == 2) {
                return biome.equals(Biomes.FOREST)
                        || biome.equals(Biomes.SAVANNA);
            }

            if (humidityBand == 3) {
                return biome.equals(Biomes.PLAINS)
                        || biome.equals(Biomes.SPARSE_JUNGLE);
            }

            if (humidityBand == 4) {
                return biome.equals(Biomes.JUNGLE)
                        || biome.equals(Biomes.SPARSE_JUNGLE)
                        || biome.equals(Biomes.SWAMP);
            }

            return biome.equals(Biomes.JUNGLE)
                    || biome.equals(Biomes.BAMBOO_JUNGLE)
                    || biome.equals(Biomes.MANGROVE_SWAMP)
                    || biome.equals(Biomes.SWAMP)
                    || biome.equals(Biomes.SPARSE_JUNGLE);
        }

        // Пустыня никогда не появляется в средней температурной полосе T3
        if (biome.equals(Biomes.DESERT) && temperatureBand == 3) {
            return false;
        }

        return true;
    }

    private static boolean isSnowyClimateBiome(ResourceKey<Biome> biome) {
        return biome.equals(Biomes.SNOWY_PLAINS)
                || biome.equals(Biomes.ICE_SPIKES)
                || biome.equals(Biomes.SNOWY_TAIGA)
                || biome.equals(Biomes.GROVE)
                || biome.equals(Biomes.SNOWY_SLOPES)
                || biome.equals(Biomes.FROZEN_PEAKS)
                || biome.equals(Biomes.JAGGED_PEAKS);
    }

    public static TerrainClass terrainClass(ResourceKey<Biome> biome) {
        if (PEAK_BIOMES.contains(biome)) {
            return TerrainClass.PEAK;
        }
        if (MOUNTAIN_BIOMES.contains(biome)) {
            return TerrainClass.MOUNTAIN;
        }
        if (WINDSWEPT_BIOMES.contains(biome)) {
            return TerrainClass.WINDSWEPT;
        }
        return TerrainClass.LAND;
    }

    public static boolean terrainCompatible(
            ResourceKey<Biome> original,
            ResourceKey<Biome> candidate
    ) {
        TerrainClass originalClass = terrainClass(original);
        TerrainClass candidateClass = terrainClass(candidate);

        /*
         * Горные/ветреные/вершинные биомы не должны появляться там,
         * где vanilla terrain не создал соответствующую климатическую
         * область.
         *
         * Обычные LAND-биомы тоже не подменяют горные области.
         */
        return originalClass == candidateClass;
    }

    private static Map<ResourceKey<Biome>, Rule> buildRules() {
        Map<ResourceKey<Biome>, Rule> rules = new LinkedHashMap<>();

        // Обычная суша
        add(rules, Biomes.PLAINS, 3, 4, 3, 3, 100, TerrainClass.LAND);
        add(rules, Biomes.SUNFLOWER_PLAINS, 3, 3, 3, 4, 28, TerrainClass.LAND);
        add(rules, Biomes.SNOWY_PLAINS, 1, 1, 1, 3, 85, TerrainClass.LAND);
        add(rules, Biomes.ICE_SPIKES, 1, 1, 4, 5, 10, TerrainClass.LAND);

        add(rules, Biomes.DESERT, 5, 5, 3, 5, 100, TerrainClass.LAND);
        add(rules, Biomes.BADLANDS, 5, 5, 1, 3, 43, TerrainClass.LAND);
        add(rules, Biomes.WOODED_BADLANDS, 5, 5, 1, 3, 27, TerrainClass.LAND);

        add(rules, Biomes.SWAMP, 3, 4, 4, 5, 70, TerrainClass.LAND);
        add(rules, Biomes.MANGROVE_SWAMP, 4, 4, 5, 5, 28, TerrainClass.LAND);

        add(rules, Biomes.FOREST, 3, 4, 2, 4, 100, TerrainClass.LAND);
        add(rules, Biomes.FLOWER_FOREST, 3, 3, 3, 4, 25, TerrainClass.LAND);
        add(rules, Biomes.BIRCH_FOREST, 3, 3, 1, 2, 70, TerrainClass.LAND);
        add(rules, Biomes.DARK_FOREST, 3, 4, 4, 5, 48, TerrainClass.LAND);
        add(rules, Biomes.PALE_GARDEN, 1, 5, 1, 5, 22, TerrainClass.LAND);
        add(rules, Biomes.OLD_GROWTH_BIRCH_FOREST, 3, 3, 5, 5, 28, TerrainClass.LAND);

        add(rules, Biomes.OLD_GROWTH_PINE_TAIGA, 2, 2, 2, 3, 42, TerrainClass.LAND);
        add(rules, Biomes.OLD_GROWTH_SPRUCE_TAIGA, 2, 2, 4, 5, 42, TerrainClass.LAND);
        add(rules, Biomes.TAIGA, 2, 2, 1, 5, 88, TerrainClass.LAND);
        add(rules, Biomes.SNOWY_TAIGA, 1, 1, 3, 5, 72, TerrainClass.LAND);

        add(rules, Biomes.SAVANNA, 4, 4, 1, 2, 90, TerrainClass.LAND);
        add(rules, Biomes.SAVANNA_PLATEAU, 4, 4, 1, 1, 45, TerrainClass.LAND);

        add(rules, Biomes.JUNGLE, 4, 4, 4, 5, 55, TerrainClass.LAND);
        add(rules, Biomes.SPARSE_JUNGLE, 4, 4, 3, 3, 42, TerrainClass.LAND);
        add(rules, Biomes.BAMBOO_JUNGLE, 4, 4, 5, 5, 23, TerrainClass.LAND);

        add(rules, Biomes.BADLANDS, 5, 5, 1, 3, 43, TerrainClass.LAND);
        add(rules, Biomes.ERODED_BADLANDS, 5, 5, 1, 3, 12, TerrainClass.LAND);
        add(rules, Biomes.WOODED_BADLANDS, 5, 5, 1, 3, 27, TerrainClass.LAND);

        // Windswept - только если vanilla terrain уже выбрал windswept cell
        add(rules, Biomes.WINDSWEPT_HILLS, 2, 3, 1, 3, 52, TerrainClass.WINDSWEPT);
        add(rules, Biomes.WINDSWEPT_GRAVELLY_HILLS, 2, 3, 1, 2, 23, TerrainClass.WINDSWEPT);
        add(rules, Biomes.WINDSWEPT_FOREST, 2, 3, 3, 5, 40, TerrainClass.WINDSWEPT);
        add(rules, Biomes.WINDSWEPT_SAVANNA, 4, 4, 1, 1, 22, TerrainClass.WINDSWEPT);

        // Mountain/slopes - только в vanilla mountain cells
        add(rules, Biomes.MEADOW, 2, 3, 2, 4, 48, TerrainClass.MOUNTAIN);
        add(rules, Biomes.CHERRY_GROVE, 3, 3, 3, 5, 23, TerrainClass.MOUNTAIN);
        add(rules, Biomes.GROVE, 1, 1, 3, 5, 42, TerrainClass.MOUNTAIN);
        add(rules, Biomes.SNOWY_SLOPES, 1, 1, 1, 5, 42, TerrainClass.MOUNTAIN);

        // Peaks - только в vanilla peak cells
        add(rules, Biomes.FROZEN_PEAKS, 1, 1, 1, 5, 26, TerrainClass.PEAK);
        add(rules, Biomes.JAGGED_PEAKS, 1, 1, 1, 5, 26, TerrainClass.PEAK);
        add(rules, Biomes.STONY_PEAKS, 3, 4, 1, 3, 26, TerrainClass.PEAK);

        return Map.copyOf(rules);
    }

    private static void add(
            Map<ResourceKey<Biome>, Rule> rules,
            ResourceKey<Biome> biome,
            int minTemperature,
            int maxTemperature,
            int minHumidity,
            int maxHumidity,
            int baseWeight,
            TerrainClass terrainClass
    ) {
        rules.put(
                biome,
                new Rule(
                        minTemperature,
                        maxTemperature,
                        minHumidity,
                        maxHumidity,
                        baseWeight,
                        terrainClass
                )
        );
    }
}
