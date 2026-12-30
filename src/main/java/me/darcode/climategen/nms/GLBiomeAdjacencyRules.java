package me.darcode.climategen.nms;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

import java.util.Map;
import java.util.Set;

public final class GLBiomeAdjacencyRules {

    public enum Family {
        COLD,
        TEMPERATE,
        WET,
        TROPICAL,
        DESERT,
        BADLANDS,
        MOUNTAIN,
        NONE
    }

    private static final Map<ResourceKey<Biome>, Family> FAMILIES = Map.ofEntries(
            Map.entry(Biomes.ICE_SPIKES, Family.COLD),
            Map.entry(Biomes.SNOWY_PLAINS, Family.COLD),
            Map.entry(Biomes.SNOWY_TAIGA, Family.COLD),
            Map.entry(Biomes.TAIGA, Family.COLD),
            Map.entry(Biomes.OLD_GROWTH_PINE_TAIGA, Family.COLD),
            Map.entry(Biomes.OLD_GROWTH_SPRUCE_TAIGA, Family.COLD),

            Map.entry(Biomes.PLAINS, Family.TEMPERATE),
            Map.entry(Biomes.SUNFLOWER_PLAINS, Family.TEMPERATE),
            Map.entry(Biomes.FOREST, Family.TEMPERATE),
            Map.entry(Biomes.FLOWER_FOREST, Family.TEMPERATE),
            Map.entry(Biomes.BIRCH_FOREST, Family.TEMPERATE),
            Map.entry(Biomes.OLD_GROWTH_BIRCH_FOREST, Family.TEMPERATE),
            Map.entry(Biomes.DARK_FOREST, Family.TEMPERATE),
            Map.entry(Biomes.PALE_GARDEN, Family.TEMPERATE),

            Map.entry(Biomes.SWAMP, Family.WET),
            Map.entry(Biomes.MANGROVE_SWAMP, Family.WET),

            Map.entry(Biomes.JUNGLE, Family.TROPICAL),
            Map.entry(Biomes.SPARSE_JUNGLE, Family.TROPICAL),
            Map.entry(Biomes.BAMBOO_JUNGLE, Family.TROPICAL),

            Map.entry(Biomes.DESERT, Family.DESERT),
            Map.entry(Biomes.SAVANNA, Family.DESERT),
            Map.entry(Biomes.SAVANNA_PLATEAU, Family.DESERT),
            Map.entry(Biomes.WINDSWEPT_SAVANNA, Family.DESERT),

            Map.entry(Biomes.BADLANDS, Family.BADLANDS),
            Map.entry(Biomes.ERODED_BADLANDS, Family.BADLANDS),
            Map.entry(Biomes.WOODED_BADLANDS, Family.BADLANDS),

            Map.entry(Biomes.MEADOW, Family.MOUNTAIN),
            Map.entry(Biomes.CHERRY_GROVE, Family.MOUNTAIN),
            Map.entry(Biomes.GROVE, Family.MOUNTAIN),
            Map.entry(Biomes.SNOWY_SLOPES, Family.MOUNTAIN),
            Map.entry(Biomes.FROZEN_PEAKS, Family.MOUNTAIN),
            Map.entry(Biomes.JAGGED_PEAKS, Family.MOUNTAIN),
            Map.entry(Biomes.STONY_PEAKS, Family.MOUNTAIN),
            Map.entry(Biomes.WINDSWEPT_HILLS, Family.MOUNTAIN),
            Map.entry(Biomes.WINDSWEPT_GRAVELLY_HILLS, Family.MOUNTAIN),
            Map.entry(Biomes.WINDSWEPT_FOREST, Family.MOUNTAIN)
    );

    private static final Set<ResourceKey<Biome>> BADLANDS = Set.of(
            Biomes.BADLANDS,
            Biomes.ERODED_BADLANDS,
            Biomes.WOODED_BADLANDS
    );

    private static final Set<ResourceKey<Biome>> JUNGLES = Set.of(
            Biomes.JUNGLE,
            Biomes.SPARSE_JUNGLE,
            Biomes.BAMBOO_JUNGLE
    );

    private static final Set<ResourceKey<Biome>> SNOWY_LAND_BIOMES = Set.of(
            Biomes.SNOWY_PLAINS,
            Biomes.ICE_SPIKES,
            Biomes.SNOWY_TAIGA,
            Biomes.GROVE,
            Biomes.SNOWY_SLOPES,
            Biomes.FROZEN_PEAKS,
            Biomes.JAGGED_PEAKS
    );

    private static final Set<ResourceKey<Biome>> UNSNOWY_TAIGA_TRANSITIONS = Set.of(
            Biomes.TAIGA,
            Biomes.OLD_GROWTH_PINE_TAIGA,
            Biomes.OLD_GROWTH_SPRUCE_TAIGA
    );

    private GLBiomeAdjacencyRules() {
    }

    public static Family family(ResourceKey<Biome> biome) {
        return FAMILIES.getOrDefault(biome, Family.NONE);
    }

    public static boolean isBadlands(ResourceKey<Biome> biome) {
        return BADLANDS.contains(biome);
    }

    public static boolean isJungle(ResourceKey<Biome> biome) {
        return JUNGLES.contains(biome);
    }

    public static boolean isSnowyLandBiome(ResourceKey<Biome> biome) {
        return SNOWY_LAND_BIOMES.contains(biome);
    }

    public static boolean isUnsnowyTaigaTransition(ResourceKey<Biome> biome) {
        return UNSNOWY_TAIGA_TRANSITIONS.contains(biome);
    }

    public static boolean hardRequirementsSatisfied(
            ResourceKey<Biome> candidate,
            Set<ResourceKey<Biome>> neighbors
    ) {
        if (candidate.equals(Biomes.PALE_GARDEN)) {
            return neighbors.contains(Biomes.DARK_FOREST);
        }

        if (candidate.equals(Biomes.MANGROVE_SWAMP)) {
            boolean hasWetAnchor = neighbors.contains(Biomes.SWAMP)
                    || neighbors.contains(Biomes.JUNGLE)
                    || neighbors.contains(Biomes.SPARSE_JUNGLE)
                    || neighbors.contains(Biomes.BAMBOO_JUNGLE);

            return hasWetAnchor && !neighbors.contains(Biomes.DESERT);
        }

        if (candidate.equals(Biomes.WOODED_BADLANDS)) {
            boolean hasSavanna = neighbors.contains(Biomes.SAVANNA)
                    || neighbors.contains(Biomes.SAVANNA_PLATEAU)
                    || neighbors.contains(Biomes.WINDSWEPT_SAVANNA);

            if (!hasSavanna) {
                return false;
            }

            if (neighbors.contains(Biomes.DESERT)
                    && !neighbors.contains(Biomes.BADLANDS)) {
                return false;
            }
        }

        return true;
    }

    public static boolean pairAllowed(
            ResourceKey<Biome> candidate,
            ResourceKey<Biome> neighbor
    ) {
        if (candidate.equals(neighbor)) {
            return true;
        }

        /*
         * Заснеженная группа может свободно соприкасаться внутри себя.
         * Наружу из неё разрешён переход только через незаснеженную тайгу:
         * TAIGA / OLD_GROWTH_PINE_TAIGA / OLD_GROWTH_SPRUCE_TAIGA
         */
        boolean candidateSnowy = isSnowyLandBiome(candidate);
        boolean neighborSnowy = isSnowyLandBiome(neighbor);

        if (candidateSnowy || neighborSnowy) {
            if (candidateSnowy && neighborSnowy) {
                return true;
            }

            ResourceKey<Biome> outside = candidateSnowy
                    ? neighbor
                    : candidate;

            return isUnsnowyTaigaTransition(outside);
        }

        if (candidate.equals(Biomes.PALE_GARDEN)) {
            return neighbor.equals(Biomes.DARK_FOREST);
        }

        if (neighbor.equals(Biomes.PALE_GARDEN)) {
            return candidate.equals(Biomes.DARK_FOREST);
        }

        if (isSavanna(candidate) && isTaiga(neighbor)
                || isSavanna(neighbor) && isTaiga(candidate)) {
            return false;
        }

        if (isPlains(candidate) && isDryHot(neighbor)
                || isPlains(neighbor) && isDryHot(candidate)) {
            return false;
        }

        if (candidate.equals(Biomes.DARK_FOREST)
                && neighbor.equals(Biomes.DESERT)
                || candidate.equals(Biomes.DESERT)
                && neighbor.equals(Biomes.DARK_FOREST)) {
            return false;
        }

        if (candidate.equals(Biomes.MANGROVE_SWAMP)
                && neighbor.equals(Biomes.DESERT)
                || candidate.equals(Biomes.DESERT)
                && neighbor.equals(Biomes.MANGROVE_SWAMP)) {
            return false;
        }

        if (isBadlands(candidate)) {
            return badlandsPairAllowed(candidate, neighbor);
        }

        if (isBadlands(neighbor)) {
            return badlandsPairAllowed(neighbor, candidate);
        }

        return true;
    }

    private static boolean badlandsPairAllowed(
            ResourceKey<Biome> badlandsBiome,
            ResourceKey<Biome> other
    ) {
        if (isBadlands(other)) {
            return true;
        }

        if (badlandsBiome.equals(Biomes.WOODED_BADLANDS)) {
            return other.equals(Biomes.DESERT)
                    || other.equals(Biomes.SAVANNA)
                    || other.equals(Biomes.SAVANNA_PLATEAU)
                    || other.equals(Biomes.WINDSWEPT_SAVANNA);
        }

        return other.equals(Biomes.DESERT);
    }

    private static boolean isPlains(ResourceKey<Biome> biome) {
        return biome.equals(Biomes.PLAINS)
                || biome.equals(Biomes.SUNFLOWER_PLAINS);
    }

    private static boolean isDryHot(ResourceKey<Biome> biome) {
        return biome.equals(Biomes.DESERT) || isBadlands(biome);
    }

    private static boolean isSavanna(ResourceKey<Biome> biome) {
        return biome.equals(Biomes.SAVANNA)
                || biome.equals(Biomes.SAVANNA_PLATEAU)
                || biome.equals(Biomes.WINDSWEPT_SAVANNA);
    }

    private static boolean isTaiga(ResourceKey<Biome> biome) {
        return biome.equals(Biomes.TAIGA)
                || biome.equals(Biomes.OLD_GROWTH_PINE_TAIGA)
                || biome.equals(Biomes.OLD_GROWTH_SPRUCE_TAIGA)
                || biome.equals(Biomes.SNOWY_TAIGA);
    }

    public static double multiplier(
            ResourceKey<Biome> candidate,
            Set<ResourceKey<Biome>> neighbors
    ) {
        if (neighbors.isEmpty()) {
            return 1.0;
        }

        int same = 0;
        int transition = 0;

        for (ResourceKey<Biome> neighbor : neighbors) {
            if (family(candidate) == family(neighbor)
                    && family(candidate) != Family.NONE) {
                same++;
            } else if (pairAllowed(candidate, neighbor)) {
                transition++;
            }
        }

        double result = 1.0;

        if (same > 0) {
            result *= 1.65 + Math.min(0.65, same * 0.16);
        }

        if (transition > 0) {
            result *= 1.05 + Math.min(0.20, transition * 0.04);
        }

        if (candidate.equals(Biomes.DESERT) && same > 0) {
            result *= 1.25;
        }

        if (isBadlands(candidate) && same > 0) {
            result *= 1.35;
        }

        return result;
    }
}
