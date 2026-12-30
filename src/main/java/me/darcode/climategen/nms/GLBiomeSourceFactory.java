package me.darcode.climategen.nms;

import com.mojang.datafixers.util.Pair;
import me.darcode.climategen.island.GLIslandField;
import me.darcode.climategen.world.GLWorldGenSettings;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

public final class GLBiomeSourceFactory {

    private static final double REPEAT_WEIGHT = 0.55;

    private static final int PRESENCE_SAMPLE_STEP = 32;
    private static final int SURFACE_SAMPLE_Y = 64;

    private static final double CLIMATE_NEIGHBOR_GAP = 0.025;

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

    private final GLIslandField islandField;

    public GLBiomeSourceFactory(GLIslandField islandField) {
        this.islandField = islandField;
    }

    public BiomeSource create(
            BiomeSource vanillaBiomeSource,
            HolderLookup.RegistryLookup<Biome> biomeLookup,
            Climate.Sampler sampler,
            long seed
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

        List<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> vanillaEntries =
                vanillaParameters.values();

        ClimateBands climateBands = ClimateBands.from(vanillaEntries);

        Map<ResourceKey<Biome>, Integer> vanillaOccurrences =
                countVanillaOccurrences(vanillaEntries);

        List<ResourceKey<Biome>> managedCandidates =
                GLBiomeClimateRulesCandidates.from(vanillaEntries);

        Set<ResourceKey<Biome>> presentBiomes = samplePresentSurfaceBiomes(
                vanillaBiomeSource,
                sampler,
                seed
        );

        Map<ResourceKey<Biome>, Integer> uses = new HashMap<>();

        for (ResourceKey<Biome> biome : presentBiomes) {
            if (GLBiomeClimateRules.isManaged(biome)) {
                uses.put(biome, 1);
            }
        }

        /*
         * Важное отличие Патча 5.4:
         *
         * Сначала назначаем climate cells в стабильном порядке.
         * При выборе очередной cell учитываем уже назначенные соседние cells
         * в climate-space.
         *
         * Это детерминировано от seed и не зависит от порядка загрузки чанков.
         */
        List<AssignedClimateCell> assigned =
                new ArrayList<>(vanillaEntries.size());

        for (int index = 0; index < vanillaEntries.size(); index++) {
            Pair<Climate.ParameterPoint, ResourceKey<Biome>> entry =
                    vanillaEntries.get(index);

            Climate.ParameterPoint point = entry.getFirst();
            ResourceKey<Biome> originalBiome = entry.getSecond();

            ResourceKey<Biome> selectedBiome;

            int temperatureBand =
                    climateBands.temperatureBand(point.temperature());

            if (originalBiome.equals(Biomes.MUSHROOM_FIELDS)) {
                selectedBiome = closestOceanBiome(
                        point,
                        vanillaEntries
                );
            } else if (originalBiome.equals(Biomes.BEACH)
                    || originalBiome.equals(Biomes.SNOWY_BEACH)) {
                /*
                 * Жёсткая синхронизация берега с температурной полосой:
                 *
                 * T1 у нас полностью заснеженный -> только SNOWY_BEACH
                 * T2-T5 незаснеженные -> только BEACH
                 *
                 * Это правило не зависит от vanilla coast choice и не может
                 * быть отменено последующим adjacency/fallback.
                 */
                selectedBiome = temperatureBand == 1
                        ? Biomes.SNOWY_BEACH
                        : Biomes.BEACH;
            } else if (!GLBiomeClimateRules.isManaged(originalBiome)) {
                selectedBiome = originalBiome;
            } else {
                int humidityBand =
                        climateBands.humidityBand(point.humidity());

                Set<ResourceKey<Biome>> neighborBiomes =
                        collectAssignedNeighbors(point, assigned);

                selectedBiome = chooseBiome(
                        point,
                        originalBiome,
                        temperatureBand,
                        humidityBand,
                        managedCandidates,
                        vanillaOccurrences,
                        uses,
                        neighborBiomes,
                        seed,
                        index,
                        Set.of()
                );

                uses.merge(selectedBiome, 1, Integer::sum);
            }

            assigned.add(
                    new AssignedClimateCell(
                            index,
                            point,
                            originalBiome,
                            selectedBiome
                    )
            );
        }

        /*
         * После первого прохода делаем несколько локальных refinement-pass.
         *
         * Они не меняют геометрию climate cells, а только повторно оценивают
         * biome holder с учётом уже полностью известного соседства.
         *
         * Двух проходов достаточно, чтобы собрать мозаичные области в более
         * цельные климатические массивы без "закрашивания" мира вручную.
         */
        List<AssignedClimateCell> refined = assigned;

        for (int pass = 0; pass < 2; pass++) {
            refined = refineAdjacency(
                    refined,
                    climateBands,
                    managedCandidates,
                    vanillaOccurrences,
                    uses,
                    seed,
                    pass
            );
        }

        refined = validateStrictAdjacency(
                refined,
                climateBands,
                managedCandidates,
                vanillaOccurrences,
                uses,
                seed
        );

        refined = ensureGuaranteedSpecialBiomes(
                refined,
                climateBands
        );

        List<Pair<Climate.ParameterPoint, Holder<Biome>>> diversified =
                new ArrayList<>(refined.size());

        for (AssignedClimateCell cell : refined) {
            diversified.add(
                    Pair.of(
                            cell.point(),
                            biomeLookup.getOrThrow(cell.selectedBiome())
                    )
            );
        }

        /*
         * Патч 6.18:
         *
         * diversifiedSource больше не является основным источником геометрии.
         * Он сохраняется только как overlay для гарантий PALE_GARDEN и
         * MANGROVE_SWAMP.
         *
         * Основная форма биомов теперь берётся из vanillaBiomeSource,
         * поэтому границы больше не повторяют нашу климатическую сетку.
         */
        BiomeSource diversifiedSource =
                MultiNoiseBiomeSource.createFromList(
                        new Climate.ParameterList<>(diversified)
                );

        return new GLRuntimeBiomeSource(
                vanillaBiomeSource,
                diversifiedSource,
                biomeLookup,
                managedCandidates,
                vanillaOccurrences,
                islandField,
                seed
        );
    }

    private List<AssignedClimateCell> ensureGuaranteedSpecialBiomes(
            List<AssignedClimateCell> cells,
            ClimateBands climateBands
    ) {
        List<AssignedClimateCell> result =
                new ArrayList<>(cells);

        /*
         * Гарантия №1:
         * если DARK_FOREST присутствует, один его climate-cell
         * обязательно становится PALE_GARDEN.
         *
         * Сначала предпочитаем DARK_FOREST, у которого есть соседний
         * DARK_FOREST climate-cell, чтобы Pale Garden не был одиночной точкой.
         */
        int paleIndex = -1;

        for (int i = 0; i < result.size(); i++) {
            AssignedClimateCell cell = result.get(i);

            if (!cell.selectedBiome().equals(Biomes.DARK_FOREST)) {
                continue;
            }

            boolean hasDarkNeighbor = collectNeighbors(
                    cell,
                    result
            ).contains(Biomes.DARK_FOREST);

            if (hasDarkNeighbor) {
                paleIndex = i;
                break;
            }

            if (paleIndex < 0) {
                paleIndex = i;
            }
        }

        if (paleIndex >= 0) {
            AssignedClimateCell cell = result.get(paleIndex);
            result.set(
                    paleIndex,
                    cell.withSelectedBiome(Biomes.PALE_GARDEN)
            );
        }

        /*
         * Гарантия №2:
         * если обычный JUNGLE существует в В5,
         * один такой climate-cell обязательно становится MANGROVE_SWAMP.
         */
        for (int i = 0; i < result.size(); i++) {
            AssignedClimateCell cell = result.get(i);

            if (!cell.selectedBiome().equals(Biomes.JUNGLE)) {
                continue;
            }

            int humidityBand = climateBands.humidityBand(
                    cell.point().humidity()
            );

            if (humidityBand != 5) {
                continue;
            }

            result.set(
                    i,
                    cell.withSelectedBiome(Biomes.MANGROVE_SWAMP)
            );
            break;
        }

        return List.copyOf(result);
    }

    private List<AssignedClimateCell> refineAdjacency(
            List<AssignedClimateCell> current,
            ClimateBands climateBands,
            List<ResourceKey<Biome>> managedCandidates,
            Map<ResourceKey<Biome>, Integer> vanillaOccurrences,
            Map<ResourceKey<Biome>, Integer> uses,
            long seed,
            int pass
    ) {
        List<AssignedClimateCell> result =
                new ArrayList<>(current.size());

        for (AssignedClimateCell cell : current) {
            if (!GLBiomeClimateRules.isManaged(cell.originalBiome())) {
                result.add(cell);
                continue;
            }

            int temperatureBand =
                    climateBands.temperatureBand(
                            cell.point().temperature()
                    );

            int humidityBand =
                    climateBands.humidityBand(
                            cell.point().humidity()
                    );

            Set<ResourceKey<Biome>> neighborBiomes =
                    collectNeighbors(
                            cell,
                            current
                    );

            ResourceKey<Biome> selected = chooseBiome(
                    cell.point(),
                    cell.originalBiome(),
                    temperatureBand,
                    humidityBand,
                    managedCandidates,
                    vanillaOccurrences,
                    uses,
                    neighborBiomes,
                    seed ^ ((long) pass * 0xD1B54A32D192ED03L),
                    cell.index(),
                    Set.of()
            );

            result.add(
                    cell.withSelectedBiome(selected)
            );
        }

        return List.copyOf(result);
    }

    private ResourceKey<Biome> chooseBiome(
            Climate.ParameterPoint target,
            ResourceKey<Biome> originalBiome,
            int temperatureBand,
            int humidityBand,
            List<ResourceKey<Biome>> managedCandidates,
            Map<ResourceKey<Biome>, Integer> vanillaOccurrences,
            Map<ResourceKey<Biome>, Integer> uses,
            Set<ResourceKey<Biome>> neighborBiomes,
            long seed,
            int entryIndex,
            Set<ResourceKey<Biome>> excluded
    ) {
        List<WeightedBiome> weighted = new ArrayList<>();

        for (ResourceKey<Biome> candidate : managedCandidates) {
            if (excluded.contains(candidate)) {
                continue;
            }

            GLBiomeClimateRules.Rule rule =
                    GLBiomeClimateRules.rule(candidate);

            if (!GLBiomeClimateRules.climateAllows(
                    candidate,
                    temperatureBand,
                    humidityBand
            )
                    || !GLBiomeClimateRules.terrainCompatible(
                            originalBiome,
                            candidate
                    )) {
                continue;
            }

            if (!neighborBiomes.isEmpty()) {
                if (!GLBiomeAdjacencyRules.hardRequirementsSatisfied(
                        candidate,
                        neighborBiomes
                )) {
                    continue;
                }

                boolean pairConflict = false;

                for (ResourceKey<Biome> neighbor : neighborBiomes) {
                    if (!GLBiomeAdjacencyRules.pairAllowed(
                            candidate,
                            neighbor
                    )) {
                        pairConflict = true;
                        break;
                    }
                }

                if (pairConflict) {
                    continue;
                }
            }

            int occurrences = Math.max(
                    1,
                    vanillaOccurrences.getOrDefault(candidate, 1)
            );

            int useCount = uses.getOrDefault(candidate, 0);

            double repeatPenalty = Math.pow(
                    REPEAT_WEIGHT,
                    useCount
            );

            double adjacencyMultiplier =
                    GLBiomeAdjacencyRules.multiplier(
                            candidate,
                            neighborBiomes
                    );

            double weight = rule.baseWeight()
                    * Math.sqrt(occurrences)
                    * repeatPenalty
                    * adjacencyMultiplier;

            if (weight > 0.0) {
                weighted.add(
                        new WeightedBiome(
                                candidate,
                                weight
                        )
                );
            }
        }

        if (weighted.isEmpty()) {
            /*
             * Жёсткая климатическая гарантия для T5/H1-H2.
             * Здесь запрещён любой не-Badlands surface biome.
             * Даже если terrain/sosedstvo отсеяли все варианты,
             * безопасный fallback всегда обычный BADLANDS.
             */
            if (temperatureBand == 5 && humidityBand <= 2) {
                return Biomes.BADLANDS;
            }

            GLBiomeClimateRules.Rule originalRule =
                    GLBiomeClimateRules.rule(originalBiome);

            if (originalRule != null
                    && GLBiomeClimateRules.climateAllows(
                            originalBiome,
                            temperatureBand,
                            humidityBand
                    )
                    && !excluded.contains(originalBiome)) {
                return originalBiome;
            }

            if (GLBiomeClimateRules.terrainClass(originalBiome)
                    == GLBiomeClimateRules.TerrainClass.LAND
                    && !excluded.contains(Biomes.PLAINS)) {
                GLBiomeClimateRules.Rule plainsRule =
                        GLBiomeClimateRules.rule(Biomes.PLAINS);

                if (plainsRule != null
                        && GLBiomeClimateRules.climateAllows(
                                Biomes.PLAINS,
                                temperatureBand,
                                humidityBand
                        )) {
                    return Biomes.PLAINS;
                }
            }

            /*
             * Нельзя возвращать originalBiome, если он запрещён климатом.
             * В таком случае возвращаем климатически безопасный LAND fallback.
             */
            if (GLBiomeClimateRules.climateAllows(
                    originalBiome,
                    temperatureBand,
                    humidityBand
            )) {
                return originalBiome;
            }

            return Biomes.PLAINS;
        }

        if (weighted.size() == 1) {
            return weighted.getFirst().biome();
        }

        SplittableRandom random = new SplittableRandom(
                mixSeed(seed, entryIndex, target)
        );

        double total = 0.0;

        for (WeightedBiome candidate : weighted) {
            total += candidate.weight();
        }

        double cursor = random.nextDouble(total);

        for (WeightedBiome candidate : weighted) {
            cursor -= candidate.weight();

            if (cursor <= 0.0) {
                return candidate.biome();
            }
        }

        return weighted.getLast().biome();
    }

    private Set<ResourceKey<Biome>> collectAssignedNeighbors(
            Climate.ParameterPoint target,
            List<AssignedClimateCell> assigned
    ) {
        Set<ResourceKey<Biome>> result = new HashSet<>();

        for (AssignedClimateCell cell : assigned) {
            if (areClimateNeighbors(target, cell.point())) {
                result.add(cell.selectedBiome());
            }
        }

        return Set.copyOf(result);
    }

    private Set<ResourceKey<Biome>> collectNeighbors(
            AssignedClimateCell target,
            List<AssignedClimateCell> cells
    ) {
        Set<ResourceKey<Biome>> result = new HashSet<>();

        for (AssignedClimateCell cell : cells) {
            if (cell.index() == target.index()) {
                continue;
            }

            if (areClimateNeighbors(
                    target.point(),
                    cell.point()
            )) {
                result.add(cell.selectedBiome());
            }
        }

        return Set.copyOf(result);
    }

    private List<AssignedClimateCell> validateStrictAdjacency(
            List<AssignedClimateCell> assigned,
            ClimateBands climateBands,
            List<ResourceKey<Biome>> managedCandidates,
            Map<ResourceKey<Biome>, Integer> vanillaOccurrences,
            Map<ResourceKey<Biome>, Integer> uses,
            long seed
    ) {
        List<AssignedClimateCell> result =
                new ArrayList<>(assigned);

        for (int pass = 0; pass < 3; pass++) {
            boolean changed = false;

            for (int i = 0; i < result.size(); i++) {
                AssignedClimateCell cell = result.get(i);

                if (!GLBiomeClimateRules.isManaged(cell.selectedBiome())) {
                    continue;
                }

                Set<ResourceKey<Biome>> neighbors =
                        collectNeighbors(cell, result);

                boolean valid =
                        GLBiomeAdjacencyRules.hardRequirementsSatisfied(
                                cell.selectedBiome(),
                                neighbors
                        );

                if (valid) {
                    for (ResourceKey<Biome> neighbor : neighbors) {
                        if (!GLBiomeAdjacencyRules.pairAllowed(
                                cell.selectedBiome(),
                                neighbor
                        )) {
                            valid = false;
                            break;
                        }
                    }
                }

                if (valid) {
                    continue;
                }

                int temperatureBand =
                        climateBands.temperatureBand(
                                cell.point().temperature()
                        );

                int humidityBand =
                        climateBands.humidityBand(
                                cell.point().humidity()
                        );

                ResourceKey<Biome> replacement = chooseBiome(
                        cell.point(),
                        cell.originalBiome(),
                        temperatureBand,
                        humidityBand,
                        managedCandidates,
                        vanillaOccurrences,
                        uses,
                        neighbors,
                        seed ^ 0xA0761D6478BD642FL ^ pass,
                        cell.index(),
                        Set.of(cell.selectedBiome())
                );

                if (!replacement.equals(cell.selectedBiome())) {
                    result.set(
                            i,
                            cell.withSelectedBiome(replacement)
                    );
                    changed = true;
                }
            }

            if (!changed) {
                break;
            }
        }

        return List.copyOf(result);
    }



    private boolean areClimateNeighbors(
            Climate.ParameterPoint first,
            Climate.ParameterPoint second
    ) {
        return parameterGap(
                first.temperature(),
                second.temperature()
        ) <= CLIMATE_NEIGHBOR_GAP
                && parameterGap(
                first.humidity(),
                second.humidity()
        ) <= CLIMATE_NEIGHBOR_GAP
                && parameterGap(
                first.continentalness(),
                second.continentalness()
        ) <= CLIMATE_NEIGHBOR_GAP
                && parameterGap(
                first.erosion(),
                second.erosion()
        ) <= CLIMATE_NEIGHBOR_GAP
                && parameterGap(
                first.depth(),
                second.depth()
        ) <= CLIMATE_NEIGHBOR_GAP
                && parameterGap(
                first.weirdness(),
                second.weirdness()
        ) <= CLIMATE_NEIGHBOR_GAP;
    }

    private Map<ResourceKey<Biome>, Integer> countVanillaOccurrences(
            List<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> entries
    ) {
        Map<ResourceKey<Biome>, Integer> result = new HashMap<>();

        for (Pair<Climate.ParameterPoint, ResourceKey<Biome>> entry : entries) {
            result.merge(entry.getSecond(), 1, Integer::sum);
        }

        return Map.copyOf(result);
    }

    private Set<ResourceKey<Biome>> samplePresentSurfaceBiomes(
            BiomeSource vanillaBiomeSource,
            Climate.Sampler sampler,
            long seed
    ) {
        Set<ResourceKey<Biome>> result = new HashSet<>();

        int min = (int) Math.floor(
                -GLWorldGenSettings.ISLAND_MAX_RADIUS
        );
        int max = (int) Math.ceil(
                GLWorldGenSettings.ISLAND_MAX_RADIUS
        );

        int quartY = Math.floorDiv(
                SURFACE_SAMPLE_Y,
                4
        );

        for (int blockZ = min;
             blockZ <= max;
             blockZ += PRESENCE_SAMPLE_STEP) {

            for (int blockX = min;
                 blockX <= max;
                 blockX += PRESENCE_SAMPLE_STEP) {

                if (islandField.sample(
                        seed,
                        blockX,
                        blockZ
                ).signedCoastDistance() < 0.0) {
                    continue;
                }

                Holder<Biome> biome =
                        vanillaBiomeSource.getNoiseBiome(
                                Math.floorDiv(blockX, 4),
                                quartY,
                                Math.floorDiv(blockZ, 4),
                                sampler
                        );

                biome.unwrapKey().ifPresent(result::add);
            }
        }

        return Set.copyOf(result);
    }

    private ResourceKey<Biome> closestOceanBiome(
            Climate.ParameterPoint mushroomPoint,
            List<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> entries
    ) {
        ResourceKey<Biome> bestBiome = Biomes.OCEAN;
        double bestDistance = Double.POSITIVE_INFINITY;

        for (Pair<Climate.ParameterPoint, ResourceKey<Biome>> entry : entries) {
            if (!OCEAN_BIOMES.contains(entry.getSecond())) {
                continue;
            }

            double distance = climateDistance(
                    mushroomPoint,
                    entry.getFirst()
            );

            if (distance < bestDistance) {
                bestDistance = distance;
                bestBiome = entry.getSecond();
            }
        }

        return bestBiome;
    }

    private double climateDistance(
            Climate.ParameterPoint first,
            Climate.ParameterPoint second
    ) {
        double temperature = parameterGap(
                first.temperature(),
                second.temperature()
        );

        double humidity = parameterGap(
                first.humidity(),
                second.humidity()
        );

        double continentalness = parameterGap(
                first.continentalness(),
                second.continentalness()
        );

        double erosion = parameterGap(
                first.erosion(),
                second.erosion()
        );

        double depth = parameterGap(
                first.depth(),
                second.depth()
        );

        double weirdness = parameterGap(
                first.weirdness(),
                second.weirdness()
        );

        double offset = Math.abs(
                Climate.unquantizeCoord(
                        first.offset() - second.offset()
                )
        );

        return square(temperature)
                + square(humidity)
                + square(continentalness)
                + square(erosion)
                + square(depth)
                + square(weirdness)
                + square(offset);
    }

    private double parameterGap(
            Climate.Parameter first,
            Climate.Parameter second
    ) {
        return Math.abs(
                Climate.unquantizeCoord(
                        first.distance(second)
                )
        );
    }

    private long mixSeed(
            long seed,
            int entryIndex,
            Climate.ParameterPoint point
    ) {
        long value = seed
                ^ ((long) entryIndex * 0x9E3779B97F4A7C15L)
                ^ point.temperature().min()
                ^ Long.rotateLeft(point.humidity().max(), 7)
                ^ Long.rotateLeft(point.continentalness().min(), 13)
                ^ Long.rotateLeft(point.erosion().max(), 21)
                ^ Long.rotateLeft(point.weirdness().min(), 31)
                ^ Long.rotateLeft(point.offset(), 43);

        value ^= value >>> 30;
        value *= 0xBF58476D1CE4E5B9L;
        value ^= value >>> 27;
        value *= 0x94D049BB133111EBL;
        value ^= value >>> 31;

        return value;
    }

    private double square(double value) {
        return value * value;
    }

    private record AssignedClimateCell(
            int index,
            Climate.ParameterPoint point,
            ResourceKey<Biome> originalBiome,
            ResourceKey<Biome> selectedBiome
    ) {
        private AssignedClimateCell withSelectedBiome(
                ResourceKey<Biome> biome
        ) {
            return new AssignedClimateCell(
                    index,
                    point,
                    originalBiome,
                    biome
            );
        }
    }

    private record WeightedBiome(
            ResourceKey<Biome> biome,
            double weight
    ) {
    }

    private record ParameterRangeKey(
            long min,
            long max
    ) {
        private static ParameterRangeKey of(
                Climate.Parameter parameter
        ) {
            return new ParameterRangeKey(
                    parameter.min(),
                    parameter.max()
            );
        }

        private double center() {
            return Climate.unquantizeCoord(
                    (min + max) / 2L
            );
        }
    }

    private record ClimateBands(
            Map<ParameterRangeKey, Integer> temperatureBands,
            Map<ParameterRangeKey, Integer> humidityBands
    ) {
        private static ClimateBands from(
                List<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> entries
        ) {
            return new ClimateBands(
                    createBands(entries, true),
                    createBands(entries, false)
            );
        }

        private int temperatureBand(
                Climate.Parameter parameter
        ) {
            return temperatureBands.getOrDefault(
                    ParameterRangeKey.of(parameter),
                    3
            );
        }

        private int humidityBand(
                Climate.Parameter parameter
        ) {
            return humidityBands.getOrDefault(
                    ParameterRangeKey.of(parameter),
                    3
            );
        }

        private static Map<ParameterRangeKey, Integer> createBands(
                List<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> entries,
                boolean temperature
        ) {
            Map<ParameterRangeKey, Double> unique =
                    new LinkedHashMap<>();

            for (Pair<Climate.ParameterPoint, ResourceKey<Biome>> entry : entries) {
                Climate.Parameter parameter = temperature
                        ? entry.getFirst().temperature()
                        : entry.getFirst().humidity();

                ParameterRangeKey key =
                        ParameterRangeKey.of(parameter);

                unique.putIfAbsent(
                        key,
                        key.center()
                );
            }

            List<Map.Entry<ParameterRangeKey, Double>> sorted =
                    new ArrayList<>(unique.entrySet());

            sorted.sort(
                    Comparator.comparingDouble(
                            Map.Entry::getValue
                    )
            );

            Map<ParameterRangeKey, Integer> result =
                    new HashMap<>();

            if (sorted.isEmpty()) {
                return Map.of();
            }

            for (int i = 0; i < sorted.size(); i++) {
                int band;

                if (sorted.size() == 1) {
                    band = 3;
                } else {
                    double normalized =
                            (double) i
                                    / (double) (sorted.size() - 1);

                    band = 1
                            + (int) Math.round(
                            normalized * 4.0
                    );

                    band = Math.max(
                            1,
                            Math.min(5, band)
                    );
                }

                result.put(
                        sorted.get(i).getKey(),
                        band
                );
            }

            return Map.copyOf(result);
        }
    }

    private static final class GLBiomeClimateRulesCandidates {

        private GLBiomeClimateRulesCandidates() {
        }

        private static List<ResourceKey<Biome>> from(
                List<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> entries
        ) {
            Set<ResourceKey<Biome>> unique =
                    new HashSet<>();

            for (Pair<Climate.ParameterPoint, ResourceKey<Biome>> entry : entries) {
                ResourceKey<Biome> biome =
                        entry.getSecond();

                if (GLBiomeClimateRules.isManaged(biome)) {
                    unique.add(biome);
                }
            }

            return List.copyOf(unique);
        }
    }
}
