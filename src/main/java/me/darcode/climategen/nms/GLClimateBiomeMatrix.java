package me.darcode.climategen.nms;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class GLClimateBiomeMatrix {

    private static final double NEIGHBOR_MAX_SHARE = 0.30;
    private static final double EDGE_WIDTH = 0.30;

    public record Candidate(
            ResourceKey<Biome> biome,
            double weight
    ) {
    }

    private enum Direction {
        NONE,
        TEMPERATURE_DOWN,
        TEMPERATURE_UP,
        HUMIDITY_DOWN,
        HUMIDITY_UP
    }

    private record Entry(
            ResourceKey<Biome> biome,
            double weight,
            Direction direction,
            boolean strictDirection
    ) {
    }

    private GLClimateBiomeMatrix() {
    }

    public static List<Candidate> candidates(
            int temperatureBand,
            int humidityBand,
            GLBiomeClimateRules.TerrainClass terrainClass,
            double temperature,
            double humidity
    ) {
        double localTemperature = localInBand(temperature, temperatureBand);
        double localHumidity = localInBand(humidity, humidityBand);

        Map<ResourceKey<Biome>, Double> result = new LinkedHashMap<>();

        for (Entry entry : ownEntries(temperatureBand, humidityBand, terrainClass)) {
            add(result, entry.biome(), entryWeight(entry, localTemperature, localHumidity));
        }

        addInherited(
                result,
                temperatureBand - 1,
                humidityBand,
                terrainClass,
                edgeToLower(localTemperature)
        );

        addInherited(
                result,
                temperatureBand + 1,
                humidityBand,
                terrainClass,
                edgeToUpper(localTemperature)
        );

        addInherited(
                result,
                temperatureBand,
                humidityBand - 1,
                terrainClass,
                edgeToLower(localHumidity)
        );

        addInherited(
                result,
                temperatureBand,
                humidityBand + 1,
                terrainClass,
                edgeToUpper(localHumidity)
        );

        return result.entrySet().stream()
                .map(entry -> new Candidate(entry.getKey(), entry.getValue()))
                .filter(candidate -> candidate.weight() > 0.0)
                .toList();
    }

    public static boolean allows(
            ResourceKey<Biome> biome,
            int temperatureBand,
            int humidityBand,
            GLBiomeClimateRules.TerrainClass terrainClass,
            double temperature,
            double humidity
    ) {
        return candidates(
                temperatureBand,
                humidityBand,
                terrainClass,
                temperature,
                humidity
        ).stream().anyMatch(candidate -> candidate.biome().equals(biome));
    }

    private static void addInherited(
            Map<ResourceKey<Biome>, Double> result,
            int neighborTemperature,
            int neighborHumidity,
            GLBiomeClimateRules.TerrainClass terrainClass,
            double edgeStrength
    ) {
        if (neighborTemperature < 1
                || neighborTemperature > 5
                || neighborHumidity < 1
                || neighborHumidity > 5
                || edgeStrength <= 0.0) {
            return;
        }

        double multiplier = edgeStrength * NEIGHBOR_MAX_SHARE;

        for (Entry entry : ownEntries(neighborTemperature, neighborHumidity, terrainClass)) {
            double inheritedWeight = entry.weight() * multiplier;
            if (entry.direction() != Direction.NONE) {
                inheritedWeight *= 0.55;
            }
            add(result, entry.biome(), inheritedWeight);
        }
    }

    private static double entryWeight(
            Entry entry,
            double localTemperature,
            double localHumidity
    ) {
        if (entry.direction() == Direction.NONE) {
            return entry.weight();
        }

        double influence = switch (entry.direction()) {
            case TEMPERATURE_DOWN -> edgeToLower(localTemperature);
            case TEMPERATURE_UP -> edgeToUpper(localTemperature);
            case HUMIDITY_DOWN -> edgeToLower(localHumidity);
            case HUMIDITY_UP -> edgeToUpper(localHumidity);
            case NONE -> 1.0;
        };

        if (entry.strictDirection()) {
            return entry.weight() * influence;
        }

        return entry.weight() * (0.18 + 0.82 * influence);
    }

    private static List<Entry> ownEntries(
            int temperatureBand,
            int humidityBand,
            GLBiomeClimateRules.TerrainClass terrainClass
    ) {
        return switch (terrainClass) {
            case LAND -> landEntries(temperatureBand, humidityBand);
            case MOUNTAIN -> mountainEntries(temperatureBand, humidityBand);
            case PEAK -> peakEntries(temperatureBand, humidityBand);
            case WINDSWEPT -> windsweptEntries(temperatureBand, humidityBand);
        };
    }

    private static List<Entry> landEntries(
            int temperatureBand,
            int humidityBand
    ) {
        List<Entry> entries = new ArrayList<>();

        switch (temperatureBand) {
            case 1 -> {
                if (humidityBand <= 2) {
                    primary(entries, Biomes.SNOWY_PLAINS, 100);
                    transition(entries, Biomes.SNOWY_TAIGA, 35, Direction.HUMIDITY_UP);
                } else if (humidityBand == 3) {
                    primary(entries, Biomes.SNOWY_PLAINS, 80);
                    primary(entries, Biomes.SNOWY_TAIGA, 70);
                    transition(entries, Biomes.SNOWY_TAIGA, 30, Direction.HUMIDITY_UP);
                } else {
                    primary(entries, Biomes.SNOWY_TAIGA, 100);
                    transition(entries, Biomes.ICE_SPIKES, 18, Direction.NONE);
                }
            }
            case 2 -> {
                if (humidityBand == 1) {
                    primary(entries, Biomes.TAIGA, 100);
                    transition(entries, Biomes.OLD_GROWTH_PINE_TAIGA, 36, Direction.HUMIDITY_UP);
                    transition(entries, Biomes.SNOWY_TAIGA, 24, Direction.TEMPERATURE_DOWN);
                } else if (humidityBand <= 3) {
                    primary(entries, Biomes.TAIGA, 95);
                    primary(entries, Biomes.OLD_GROWTH_PINE_TAIGA, 54);
                    transition(entries, Biomes.SNOWY_TAIGA, 22, Direction.TEMPERATURE_DOWN);
                    transition(entries, Biomes.FOREST, 32, Direction.TEMPERATURE_UP);
                } else {
                    primary(entries, Biomes.OLD_GROWTH_SPRUCE_TAIGA, 82);
                    primary(entries, Biomes.TAIGA, 68);
                    transition(entries, Biomes.FOREST, 30, Direction.TEMPERATURE_UP);
                }
            }
            case 3 -> {
                if (humidityBand == 1) {
                    primary(entries, Biomes.BIRCH_FOREST, 100);
                    transition(entries, Biomes.FOREST, 36, Direction.HUMIDITY_UP);
                } else if (humidityBand == 2) {
                    primary(entries, Biomes.FOREST, 100);
                    transition(entries, Biomes.BIRCH_FOREST, 34, Direction.HUMIDITY_DOWN);
                    transition(entries, Biomes.FLOWER_FOREST, 22, Direction.NONE);
                } else if (humidityBand == 3) {
                    primary(entries, Biomes.PLAINS, 100);
                    transition(entries, Biomes.SUNFLOWER_PLAINS, 28, Direction.NONE);
                    transition(entries, Biomes.FLOWER_FOREST, 24, Direction.NONE);
                    transition(entries, Biomes.FOREST, 32, Direction.HUMIDITY_DOWN);
                    transition(entries, Biomes.FOREST, 32, Direction.HUMIDITY_UP);
                } else if (humidityBand == 4) {
                    primary(entries, Biomes.FOREST, 100);
                    transition(entries, Biomes.FLOWER_FOREST, 28, Direction.NONE);
                    transition(entries, Biomes.SWAMP, 20, Direction.NONE);
                } else {
                    primary(entries, Biomes.DARK_FOREST, 90);
                    primary(entries, Biomes.OLD_GROWTH_BIRCH_FOREST, 44);
                    transition(entries, Biomes.PALE_GARDEN, 18, Direction.NONE);
                    transition(entries, Biomes.SWAMP, 22, Direction.NONE);
                }
            }
            case 4 -> {
                if (humidityBand == 1) {
                    primary(entries, Biomes.SAVANNA, 100);
                    primary(entries, Biomes.SAVANNA_PLATEAU, 42);
                    transition(entries, Biomes.SAVANNA, 25, Direction.TEMPERATURE_UP);
                } else if (humidityBand == 2) {
                    primary(entries, Biomes.FOREST, 100);
                    transition(entries, Biomes.SAVANNA, 42, Direction.HUMIDITY_DOWN);
                    transition(entries, Biomes.SAVANNA, 28, Direction.TEMPERATURE_UP);
                } else if (humidityBand == 3) {
                    primary(entries, Biomes.PLAINS, 82);
                    primary(entries, Biomes.SPARSE_JUNGLE, 70);
                    transition(entries, Biomes.PLAINS, 30, Direction.TEMPERATURE_DOWN);
                    transition(entries, Biomes.SPARSE_JUNGLE, 38, Direction.TEMPERATURE_UP);
                } else if (humidityBand == 4) {
                    primary(entries, Biomes.JUNGLE, 100);
                    transition(entries, Biomes.SWAMP, 26, Direction.NONE);
                    transition(entries, Biomes.SPARSE_JUNGLE, 36, Direction.TEMPERATURE_UP);
                    transition(entries, Biomes.SPARSE_JUNGLE, 26, Direction.HUMIDITY_DOWN);
                } else {
                    primary(entries, Biomes.JUNGLE, 95);
                    primary(entries, Biomes.BAMBOO_JUNGLE, 45);
                    transition(entries, Biomes.SWAMP, 24, Direction.NONE);
                    transition(entries, Biomes.MANGROVE_SWAMP, 20, Direction.NONE);
                    transition(entries, Biomes.SPARSE_JUNGLE, 36, Direction.TEMPERATURE_UP);
                }
            }
            case 5 -> {
                if (humidityBand == 1) {
                    primary(entries, Biomes.BADLANDS, 100);
                    transition(entries, Biomes.ERODED_BADLANDS, 36, Direction.NONE);
                    transition(entries, Biomes.WOODED_BADLANDS, 30, Direction.TEMPERATURE_DOWN);
                } else if (humidityBand == 2) {
                    primary(entries, Biomes.BADLANDS, 100);
                    transition(entries, Biomes.WOODED_BADLANDS, 36, Direction.TEMPERATURE_DOWN);
                    transition(entries, Biomes.ERODED_BADLANDS, 26, Direction.NONE);
                } else if (humidityBand == 3) {
                    primary(entries, Biomes.DESERT, 85);
                    primary(entries, Biomes.BADLANDS, 70);
                    transition(entries, Biomes.ERODED_BADLANDS, 32, Direction.NONE);
                    transition(entries, Biomes.WOODED_BADLANDS, 28, Direction.HUMIDITY_DOWN);
                } else {
                    primary(entries, Biomes.DESERT, 100);
                    transition(entries, Biomes.SPARSE_JUNGLE, 30, Direction.TEMPERATURE_DOWN, true);
                }
            }
            default -> {
            }
        }

        return List.copyOf(entries);
    }

    private static List<Entry> mountainEntries(
            int temperatureBand,
            int humidityBand
    ) {
        List<Entry> entries = new ArrayList<>();

        switch (temperatureBand) {
            case 1 -> {
                if (humidityBand >= 3) {
                    primary(entries, Biomes.GROVE, 72);
                }
                primary(entries, Biomes.SNOWY_SLOPES, 100);
            }
            case 2 -> primary(entries, Biomes.GROVE, 100);
            case 3 -> {
                primary(entries, Biomes.MEADOW, 100);
                if (humidityBand >= 3) {
                    primary(entries, Biomes.CHERRY_GROVE, 42);
                }
            }
            case 4 -> primary(entries, Biomes.MEADOW, 100);
            case 5 -> {
                if (humidityBand <= 3) {
                    primary(entries, Biomes.ERODED_BADLANDS, 80);
                    primary(entries, Biomes.STONY_PEAKS, 45);
                } else {
                    primary(entries, Biomes.STONY_PEAKS, 100);
                }
            }
            default -> {
            }
        }

        return List.copyOf(entries);
    }

    private static List<Entry> peakEntries(
            int temperatureBand,
            int humidityBand
    ) {
        List<Entry> entries = new ArrayList<>();

        if (temperatureBand == 1) {
            primary(entries, Biomes.FROZEN_PEAKS, 82);
            primary(entries, Biomes.JAGGED_PEAKS, 70);
            return List.copyOf(entries);
        }

        if (temperatureBand == 2) {
            primary(entries, Biomes.JAGGED_PEAKS, 100);
            return List.copyOf(entries);
        }

        primary(entries, Biomes.STONY_PEAKS, 100);
        return List.copyOf(entries);
    }

    private static List<Entry> windsweptEntries(
            int temperatureBand,
            int humidityBand
    ) {
        List<Entry> entries = new ArrayList<>();

        switch (temperatureBand) {
            case 1 -> {
                primary(entries, Biomes.WINDSWEPT_GRAVELLY_HILLS, 80);
                primary(entries, Biomes.WINDSWEPT_HILLS, 55);
            }
            case 2 -> {
                if (humidityBand >= 4) {
                    primary(entries, Biomes.WINDSWEPT_FOREST, 100);
                } else if (humidityBand == 1) {
                    primary(entries, Biomes.WINDSWEPT_GRAVELLY_HILLS, 100);
                } else {
                    primary(entries, Biomes.WINDSWEPT_HILLS, 100);
                }
            }
            case 3 -> {
                if (humidityBand == 1) {
                    primary(entries, Biomes.WINDSWEPT_GRAVELLY_HILLS, 92);
                } else if (humidityBand == 3) {
                    primary(entries, Biomes.WINDSWEPT_HILLS, 100);
                } else {
                    primary(entries, Biomes.WINDSWEPT_FOREST, 100);
                }
            }
            case 4 -> {
                if (humidityBand == 1) {
                    primary(entries, Biomes.WINDSWEPT_SAVANNA, 100);
                } else if (humidityBand == 3) {
                    primary(entries, Biomes.WINDSWEPT_HILLS, 85);
                } else {
                    primary(entries, Biomes.WINDSWEPT_FOREST, 100);
                }
            }
            case 5 -> {
                if (humidityBand == 2) {
                    primary(entries, Biomes.WOODED_BADLANDS, 78);
                } else {
                    primary(entries, Biomes.ERODED_BADLANDS, 100);
                }
            }
            default -> {
            }
        }

        return List.copyOf(entries);
    }

    private static void primary(
            List<Entry> entries,
            ResourceKey<Biome> biome,
            double weight
    ) {
        entries.add(new Entry(biome, weight, Direction.NONE, false));
    }

    private static void transition(
            List<Entry> entries,
            ResourceKey<Biome> biome,
            double weight,
            Direction direction
    ) {
        transition(entries, biome, weight, direction, false);
    }

    private static void transition(
            List<Entry> entries,
            ResourceKey<Biome> biome,
            double weight,
            Direction direction,
            boolean strictDirection
    ) {
        entries.add(new Entry(biome, weight, direction, strictDirection));
    }

    private static void add(
            Map<ResourceKey<Biome>, Double> result,
            ResourceKey<Biome> biome,
            double weight
    ) {
        if (weight <= 0.0) {
            return;
        }

        result.merge(biome, weight, Double::sum);
    }

    private static double localInBand(
            double normalized,
            int band
    ) {
        double local = normalized * 5.0 - (band - 1);
        return clamp(local, 0.0, 1.0);
    }

    private static double edgeToLower(double local) {
        if (local >= EDGE_WIDTH) {
            return 0.0;
        }

        return smoothstep((EDGE_WIDTH - local) / EDGE_WIDTH);
    }

    private static double edgeToUpper(double local) {
        if (local <= 1.0 - EDGE_WIDTH) {
            return 0.0;
        }

        return smoothstep((local - (1.0 - EDGE_WIDTH)) / EDGE_WIDTH);
    }

    private static double smoothstep(double value) {
        double clamped = clamp(value, 0.0, 1.0);
        return clamped * clamped * (3.0 - 2.0 * clamped);
    }

    private static double clamp(
            double value,
            double min,
            double max
    ) {
        return Math.max(min, Math.min(max, value));
    }
}
