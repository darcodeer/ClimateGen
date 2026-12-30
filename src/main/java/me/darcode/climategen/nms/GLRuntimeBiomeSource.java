package me.darcode.climategen.nms;

import com.mojang.serialization.MapCodec;
import me.darcode.climategen.island.GLClimateField;
import me.darcode.climategen.island.GLClimateSample;
import me.darcode.climategen.island.GLIslandField;
import me.darcode.climategen.island.GLIslandZone;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

public final class GLRuntimeBiomeSource extends BiomeSource {

    private static final float OCEAN_CONTINENTALNESS_MAX = -0.19F;
    private static final float INLAND_CONTINENTALNESS_MIN = -0.11F;

    private static final Set<ResourceKey<Biome>> OCEAN_BIOMES = Set.of(
            Biomes.WARM_OCEAN,
            Biomes.LUKEWARM_OCEAN,
            Biomes.DEEP_LUKEWARM_OCEAN,
            Biomes.OCEAN,
            Biomes.DEEP_OCEAN,
            Biomes.COLD_OCEAN,
            Biomes.DEEP_COLD_OCEAN,
            Biomes.FROZEN_OCEAN,
            Biomes.DEEP_FROZEN_OCEAN
    );

    private final BiomeSource vanillaSource;
    private final BiomeSource overlaySource;
    private final HolderLookup.RegistryLookup<Biome> biomeLookup;
    private final List<ResourceKey<Biome>> managedCandidates;
    private final Map<ResourceKey<Biome>, Integer> vanillaOccurrences;
    private final GLIslandField islandField;
    private final long seed;

    private final GLClimateField climateField = new GLClimateField();
    private final MapCodec<GLRuntimeBiomeSource> codec = MapCodec.unit(this);

    public GLRuntimeBiomeSource(
            BiomeSource vanillaSource,
            BiomeSource overlaySource,
            HolderLookup.RegistryLookup<Biome> biomeLookup,
            List<ResourceKey<Biome>> managedCandidates,
            Map<ResourceKey<Biome>, Integer> vanillaOccurrences,
            GLIslandField islandField,
            long seed
    ) {
        this.vanillaSource = vanillaSource;
        this.overlaySource = overlaySource;
        this.biomeLookup = biomeLookup;
        this.managedCandidates = List.copyOf(managedCandidates);
        this.vanillaOccurrences = Map.copyOf(vanillaOccurrences);
        this.islandField = islandField;
        this.seed = seed;
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() {
        return codec;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        LinkedHashSet<Holder<Biome>> result = new LinkedHashSet<>(vanillaSource.possibleBiomes());
        result.addAll(overlaySource.possibleBiomes());

        for (ResourceKey<Biome> biome : managedCandidates) {
            result.add(biomeLookup.getOrThrow(biome));
        }

        result.add(biomeLookup.getOrThrow(Biomes.BEACH));
        result.add(biomeLookup.getOrThrow(Biomes.SNOWY_BEACH));

        return result.stream();
    }

    @Override
    public Holder<Biome> getNoiseBiome(
            int quartX,
            int quartY,
            int quartZ,
            Climate.Sampler sampler
    ) {
        Holder<Biome> vanillaChoice = vanillaSource.getNoiseBiome(
                quartX,
                quartY,
                quartZ,
                sampler
        );

        ResourceKey<Biome> originalBiome = vanillaChoice.unwrapKey().orElse(null);
        if (originalBiome == null) {
            return vanillaChoice;
        }

        int blockX = quartX << 2;
        int blockZ = quartZ << 2;

        GLClimateSample climate = climateField.sample(seed, blockX, blockZ);
        int temperatureBand = band(climate.temperature());
        int humidityBand = band(climate.humidity());

        GLIslandZone islandZone = islandField.sample(seed, blockX, blockZ).zone();

        Climate.TargetPoint actualNoisePoint = sampler.sample(quartX, quartY, quartZ);
        float continentalness = Climate.unquantizeCoord(actualNoisePoint.continentalness());

        boolean originalIsOcean = OCEAN_BIOMES.contains(originalBiome);

        if (originalIsOcean && continentalness >= INLAND_CONTINENTALNESS_MIN) {
            return safeFallback(temperatureBand, humidityBand);
        }

        if (islandZone == GLIslandZone.LAND && originalIsOcean) {
            return safeFallback(temperatureBand, humidityBand);
        }

        if ((islandZone == GLIslandZone.OCEAN || islandZone == GLIslandZone.OUTSIDE_WORLD)
                && continentalness < OCEAN_CONTINENTALNESS_MAX
                && !originalIsOcean) {
            return oceanFallback(temperatureBand, false);
        }

        if (originalIsOcean) {
            return oceanFallback(temperatureBand, isDeepOcean(originalBiome));
        }

        if (originalBiome.equals(Biomes.BEACH) || originalBiome.equals(Biomes.SNOWY_BEACH)) {
            return biomeLookup.getOrThrow(
                    temperatureBand == 1 ? Biomes.SNOWY_BEACH : Biomes.BEACH
            );
        }

        if (originalBiome.equals(Biomes.STONY_SHORE)) {
            return vanillaChoice;
        }

        GLBiomeClimateRules.TerrainClass terrainClass = GLBiomeClimateRules.terrainClass(originalBiome);

        Holder<Biome> special = specialOverlay(
                quartX,
                quartY,
                quartZ,
                sampler,
                temperatureBand,
                humidityBand
        );

        if (special != null) {
            return special;
        }

        if (GLClimateBiomeMatrix.allows(
                originalBiome,
                temperatureBand,
                humidityBand,
                terrainClass,
                climate.temperature(),
                climate.humidity()
        )) {
            return vanillaChoice;
        }

        ResourceKey<Biome> replacement = chooseReplacement(
                originalBiome,
                temperatureBand,
                humidityBand,
                terrainClass,
                climate.temperature(),
                climate.humidity()
        );

        if (replacement != null) {
            return biomeLookup.getOrThrow(replacement);
        }

        if (!GLBiomeClimateRules.isManaged(originalBiome)) {
            return vanillaChoice;
        }

        return safeFallback(temperatureBand, humidityBand);
    }

    private Holder<Biome> specialOverlay(
            int quartX,
            int quartY,
            int quartZ,
            Climate.Sampler sampler,
            int temperatureBand,
            int humidityBand
    ) {
        Holder<Biome> overlayChoice = overlaySource.getNoiseBiome(
                quartX,
                quartY,
                quartZ,
                sampler
        );

        ResourceKey<Biome> overlayBiome = overlayChoice.unwrapKey().orElse(null);
        if (overlayBiome == null) {
            return null;
        }

        if (overlayBiome.equals(Biomes.PALE_GARDEN)
                && hasNearbyBiome(
                overlaySource,
                quartX,
                quartY,
                quartZ,
                sampler,
                Set.of(Biomes.DARK_FOREST)
        )) {
            return biomeLookup.getOrThrow(Biomes.PALE_GARDEN);
        }

        if (overlayBiome.equals(Biomes.MANGROVE_SWAMP)
                && temperatureBand == 4
                && humidityBand == 5
                && !hasNearbyBiome(
                overlaySource,
                quartX,
                quartY,
                quartZ,
                sampler,
                Set.of(Biomes.DESERT)
        )) {
            return biomeLookup.getOrThrow(Biomes.MANGROVE_SWAMP);
        }

        return null;
    }

    private ResourceKey<Biome> chooseReplacement(
            ResourceKey<Biome> originalBiome,
            int temperatureBand,
            int humidityBand,
            GLBiomeClimateRules.TerrainClass terrainClass,
            double temperature,
            double humidity
    ) {
        List<WeightedBiome> candidates = new ArrayList<>();

        for (GLClimateBiomeMatrix.Candidate candidate : GLClimateBiomeMatrix.candidates(
                temperatureBand,
                humidityBand,
                terrainClass,
                temperature,
                humidity
        )) {
            ResourceKey<Biome> biome = candidate.biome();

            if (biome.equals(Biomes.PALE_GARDEN) || biome.equals(Biomes.MANGROVE_SWAMP)) {
                continue;
            }

            double weight = candidate.weight()
                    * affinity(originalBiome, biome)
                    * Math.sqrt(Math.max(1, vanillaOccurrences.getOrDefault(biome, 1)));

            if (weight > 0.0) {
                candidates.add(new WeightedBiome(biome, weight));
            }
        }

        if (candidates.isEmpty()) {
            return null;
        }

        if (candidates.size() == 1) {
            return candidates.getFirst().biome();
        }

        double total = 0.0;
        for (WeightedBiome candidate : candidates) {
            total += candidate.weight();
        }

        long selectionSeed = selectionSeed(
                originalBiome,
                temperatureBand,
                humidityBand,
                terrainClass
        );

        double cursor = unit(selectionSeed) * total;

        for (WeightedBiome candidate : candidates) {
            cursor -= candidate.weight();
            if (cursor <= 0.0) {
                return candidate.biome();
            }
        }

        return candidates.getLast().biome();
    }

    private double affinity(
            ResourceKey<Biome> originalBiome,
            ResourceKey<Biome> candidate
    ) {
        double result = 1.0;

        if (originalBiome.equals(candidate)) {
            result *= 3.0;
        }

        GLBiomeAdjacencyRules.Family originalFamily = GLBiomeAdjacencyRules.family(originalBiome);
        GLBiomeAdjacencyRules.Family candidateFamily = GLBiomeAdjacencyRules.family(candidate);

        if (originalFamily == candidateFamily && candidateFamily != GLBiomeAdjacencyRules.Family.NONE) {
            result *= 1.85;
        }

        if (isSnowy(originalBiome) && isSnowy(candidate)) {
            result *= 2.10;
        }

        if (isTaigaLike(originalBiome) && (isTaigaLike(candidate) || isForestLike(candidate))) {
            result *= 1.70;
        }

        if (isForestLike(originalBiome) && (isForestLike(candidate) || isPlainsLike(candidate))) {
            result *= 1.55;
        }

        if (isPlainsLike(originalBiome)
                && (isPlainsLike(candidate) || isForestLike(candidate) || isSavanna(candidate))) {
            result *= 1.45;
        }

        if (isSavanna(originalBiome)
                && (isSavanna(candidate) || candidate.equals(Biomes.DESERT) || candidate.equals(Biomes.WOODED_BADLANDS))) {
            result *= 1.85;
        }

        if (isDesertLike(originalBiome)
                && (candidate.equals(Biomes.DESERT) || isBadlands(candidate) || isSavanna(candidate))) {
            result *= 1.95;
        }

        if (isBadlands(originalBiome)
                && (isBadlands(candidate) || candidate.equals(Biomes.DESERT) || isSavanna(candidate))) {
            result *= 2.05;
        }

        if (isJungleLike(originalBiome)
                && (isJungleLike(candidate) || isSwampLike(candidate) || candidate.equals(Biomes.DARK_FOREST))) {
            result *= 1.95;
        }

        if (isSwampLike(originalBiome)
                && (isSwampLike(candidate) || isJungleLike(candidate) || candidate.equals(Biomes.DARK_FOREST))) {
            result *= 1.90;
        }

        return result;
    }

    private boolean hasNearbyBiome(
            BiomeSource source,
            int quartX,
            int quartY,
            int quartZ,
            Climate.Sampler sampler,
            Set<ResourceKey<Biome>> targets
    ) {
        int[] radii = {4, 8};

        for (int radius : radii) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }

                    Holder<Biome> nearby = source.getNoiseBiome(
                            quartX + dx * radius,
                            quartY,
                            quartZ + dz * radius,
                            sampler
                    );

                    ResourceKey<Biome> nearbyKey = nearby.unwrapKey().orElse(null);
                    if (nearbyKey != null && targets.contains(nearbyKey)) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    private Holder<Biome> oceanFallback(
            int temperatureBand,
            boolean deep
    ) {
        ResourceKey<Biome> biome = switch (temperatureBand) {
            case 1 -> deep ? Biomes.DEEP_FROZEN_OCEAN : Biomes.FROZEN_OCEAN;
            case 2 -> deep ? Biomes.DEEP_COLD_OCEAN : Biomes.COLD_OCEAN;
            case 3 -> deep ? Biomes.DEEP_OCEAN : Biomes.OCEAN;
            case 4 -> deep ? Biomes.DEEP_LUKEWARM_OCEAN : Biomes.LUKEWARM_OCEAN;
            case 5 -> Biomes.WARM_OCEAN;
            default -> Biomes.OCEAN;
        };

        return biomeLookup.getOrThrow(biome);
    }

    private boolean isDeepOcean(ResourceKey<Biome> biome) {
        return biome.equals(Biomes.DEEP_FROZEN_OCEAN)
                || biome.equals(Biomes.DEEP_COLD_OCEAN)
                || biome.equals(Biomes.DEEP_OCEAN)
                || biome.equals(Biomes.DEEP_LUKEWARM_OCEAN);
    }

    private Holder<Biome> safeFallback(
            int temperatureBand,
            int humidityBand
    ) {
        ResourceKey<Biome> biome = switch (temperatureBand) {
            case 1 -> humidityBand >= 4 ? Biomes.SNOWY_TAIGA : Biomes.SNOWY_PLAINS;
            case 2 -> Biomes.TAIGA;
            case 3 -> {
                if (humidityBand == 1) {
                    yield Biomes.BIRCH_FOREST;
                }
                if (humidityBand == 3) {
                    yield Biomes.PLAINS;
                }
                if (humidityBand >= 4) {
                    yield Biomes.DARK_FOREST;
                }
                yield Biomes.FOREST;
            }
            case 4 -> {
                if (humidityBand <= 2) {
                    yield Biomes.SAVANNA;
                }
                if (humidityBand == 3) {
                    yield Biomes.PLAINS;
                }
                yield Biomes.JUNGLE;
            }
            case 5 -> humidityBand <= 2 ? Biomes.BADLANDS : Biomes.DESERT;
            default -> Biomes.PLAINS;
        };

        return biomeLookup.getOrThrow(biome);
    }

    private boolean isBadlands(ResourceKey<Biome> biome) {
        return biome.equals(Biomes.BADLANDS)
                || biome.equals(Biomes.ERODED_BADLANDS)
                || biome.equals(Biomes.WOODED_BADLANDS);
    }

    private boolean isSavanna(ResourceKey<Biome> biome) {
        return biome.equals(Biomes.SAVANNA)
                || biome.equals(Biomes.SAVANNA_PLATEAU)
                || biome.equals(Biomes.WINDSWEPT_SAVANNA);
    }

    private boolean isTaigaLike(ResourceKey<Biome> biome) {
        return biome.equals(Biomes.TAIGA)
                || biome.equals(Biomes.OLD_GROWTH_PINE_TAIGA)
                || biome.equals(Biomes.OLD_GROWTH_SPRUCE_TAIGA)
                || biome.equals(Biomes.SNOWY_TAIGA);
    }

    private boolean isForestLike(ResourceKey<Biome> biome) {
        return biome.equals(Biomes.FOREST)
                || biome.equals(Biomes.FLOWER_FOREST)
                || biome.equals(Biomes.BIRCH_FOREST)
                || biome.equals(Biomes.OLD_GROWTH_BIRCH_FOREST)
                || biome.equals(Biomes.DARK_FOREST)
                || biome.equals(Biomes.PALE_GARDEN);
    }

    private boolean isPlainsLike(ResourceKey<Biome> biome) {
        return biome.equals(Biomes.PLAINS)
                || biome.equals(Biomes.SUNFLOWER_PLAINS)
                || biome.equals(Biomes.SNOWY_PLAINS);
    }

    private boolean isJungleLike(ResourceKey<Biome> biome) {
        return biome.equals(Biomes.JUNGLE)
                || biome.equals(Biomes.SPARSE_JUNGLE)
                || biome.equals(Biomes.BAMBOO_JUNGLE);
    }

    private boolean isSwampLike(ResourceKey<Biome> biome) {
        return biome.equals(Biomes.SWAMP)
                || biome.equals(Biomes.MANGROVE_SWAMP);
    }

    private boolean isDesertLike(ResourceKey<Biome> biome) {
        return biome.equals(Biomes.DESERT) || isSavanna(biome);
    }

    private boolean isSnowy(ResourceKey<Biome> biome) {
        return biome.equals(Biomes.SNOWY_PLAINS)
                || biome.equals(Biomes.ICE_SPIKES)
                || biome.equals(Biomes.SNOWY_TAIGA)
                || biome.equals(Biomes.GROVE)
                || biome.equals(Biomes.SNOWY_SLOPES)
                || biome.equals(Biomes.FROZEN_PEAKS)
                || biome.equals(Biomes.JAGGED_PEAKS);
    }

    private int band(double normalized) {
        double value = Math.max(0.0, Math.min(0.999999999, normalized));
        return 1 + (int) Math.floor(value * 5.0);
    }

    private long selectionSeed(
            ResourceKey<Biome> originalBiome,
            int temperatureBand,
            int humidityBand,
            GLBiomeClimateRules.TerrainClass terrainClass
    ) {
        long value = seed;
        value ^= originalBiome.identifier().hashCode() * 0x9E3779B97F4A7C15L;
        value ^= ((long) temperatureBand << 40);
        value ^= ((long) humidityBand << 32);
        value ^= ((long) terrainClass.ordinal() << 24);
        return mix64(value);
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

    private record WeightedBiome(
            ResourceKey<Biome> biome,
            double weight
    ) {
    }
}
