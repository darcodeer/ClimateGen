package me.darcode.climategen.nms;

import me.darcode.climategen.island.GLClimateField;
import me.darcode.climategen.island.GLIslandField;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderOwner;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.TerrainProvider;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.NoiseRouterData;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

public final class GLNoiseRouterFactory {

    private static final ResourceKey<DensityFunction> SLOPED_CHEESE =
            densityKey("overworld/sloped_cheese");

    private static final ResourceKey<DensityFunction> BASE_3D_NOISE =
            densityKey("overworld/base_3d_noise");

    private final GLIslandField islandField;

    public GLNoiseRouterFactory(GLIslandField islandField) {
        this.islandField = islandField;
    }

    public LevelStem create(
            LevelStem vanillaStem,
            HolderLookup.RegistryLookup<DensityFunction> densityLookup,
            HolderLookup.RegistryLookup<NormalNoise.NoiseParameters> noiseLookup,
            HolderLookup.RegistryLookup<Biome> biomeLookup,
            long seed,
            GLWorldGenProbe probe
    ) {
        if (!(vanillaStem.generator() instanceof NoiseBasedChunkGenerator vanillaGenerator)) {
            throw new IllegalStateException("Overworld не использует NoiseBasedChunkGenerator");
        }

        islandField.prewarm(seed);

        NoiseGeneratorSettings vanillaSettings = vanillaGenerator.generatorSettings().value();
        NoiseRouter vanillaRouter = vanillaSettings.noiseRouter();

        DensityFunction vanillaContinents = unwrap(vanillaRouter.continents());
        DensityFunction vanillaErosion = unwrap(vanillaRouter.erosion());
        DensityFunction vanillaRidges = unwrap(vanillaRouter.ridges());
        DensityFunction ridgesFolded = densityLookup.getOrThrow(
                NoiseRouterData.RIDGES_FOLDED
        ).value();

        DensityFunction islandContinents = DensityFunctions.cache2d(
                new GLIslandContinentalnessDensity(
                        vanillaContinents,
                        islandField,
                        seed,
                        probe
                )
        );

        TerrainFunctions terrain = createVanillaTerrainFunctions(
                islandContinents,
                vanillaErosion,
                vanillaRidges,
                ridgesFolded,
                densityLookup,
                noiseLookup
        );

        Map<ResourceKey<DensityFunction>, DensityFunction> overrides =
                new LinkedHashMap<>();
        overrides.put(NoiseRouterData.CONTINENTS, islandContinents);
        overrides.put(NoiseRouterData.OFFSET, terrain.offset());
        overrides.put(NoiseRouterData.FACTOR, terrain.factor());
        overrides.put(NoiseRouterData.JAGGEDNESS, terrain.jaggedness());
        overrides.put(NoiseRouterData.DEPTH, terrain.depth());
        overrides.put(SLOPED_CHEESE, terrain.slopedCheese());

        HolderGetter<DensityFunction> runtimeDensityLookup =
                new OverrideDensityGetter(densityLookup, overrides);

        /*
         * Важный момент Патча 4.0:
         * Не пытаемся вручную переписывать готовый vanilla finalDensity.
         *
         * Даём Mojang NoiseRouterData.overworld() lookup, в котором только
         * шесть terrain-функций заменены нашими runtime holder-ами.
         *
         * Поэтому сама vanilla-логика заново собирает:
         * - preliminarySurfaceLevel
         * - underground caves
         * - finalDensity
         * - slides
         * - noodle/spaghetti/pillars
         *
         * Все эти функции уже получают наш sloped_cheese.
         */
        NoiseRouter terrainRouter = GLNoiseRouterDataBridge.createOverworld(
                runtimeDensityLookup,
                noiseLookup
        );

        GLClimateField climateField = new GLClimateField();

        DensityFunction climateTemperature = DensityFunctions.cache2d(
                new GLClimateDensity(
                        climateField,
                        seed,
                        GLClimateDensity.Axis.TEMPERATURE
                )
        );

        /*
         * Патч 6.27:
         * temperature остаётся нашим климатическим шумом,
         * а humidity снова берётся из vanilla seed.
         *
         * В NoiseRouter humidity называется vegetation.
         */
        NoiseRouter customRouter = new NoiseRouter(
                terrainRouter.barrierNoise(),
                terrainRouter.fluidLevelFloodednessNoise(),
                terrainRouter.fluidLevelSpreadNoise(),
                terrainRouter.lavaNoise(),
                climateTemperature,
                terrainRouter.vegetation(),
                terrainRouter.continents(),
                terrainRouter.erosion(),
                terrainRouter.depth(),
                terrainRouter.ridges(),
                terrainRouter.preliminarySurfaceLevel(),
                terrainRouter.finalDensity(),
                terrainRouter.veinToggle(),
                terrainRouter.veinRidged(),
                terrainRouter.veinGap()
        );

        NoiseGeneratorSettings customSettings = new NoiseGeneratorSettings(
                vanillaSettings.noiseSettings(),
                vanillaSettings.defaultBlock(),
                vanillaSettings.defaultFluid(),
                customRouter,
                vanillaSettings.surfaceRule(),
                vanillaSettings.spawnTarget(),
                vanillaSettings.seaLevel(),
                vanillaSettings.disableMobGeneration(),
                vanillaSettings.aquifersEnabled(),
                vanillaSettings.oreVeinsEnabled(),
                vanillaSettings.useLegacyRandomSource()
        );

        /*
         * Патч 6.32:
         * Vanilla MultiNoise остаётся основой распределения биомов.
         * Корректируются только явные климатические конфликты в T1 и T3.
         * T0/T2/T4 и рельефные варианты не переписываются.
         */
        BiomeSource vanillaBiomeSource =
                GLVanillaBiomeSourceFactory.createClimateSeparated(
                        biomeLookup
                );

        NoiseBasedChunkGenerator customGenerator = new NoiseBasedChunkGenerator(
                vanillaBiomeSource,
                Holder.direct(customSettings)
        );

        return new LevelStem(
                vanillaStem.type(),
                customGenerator
        );
    }

    private TerrainFunctions createVanillaTerrainFunctions(
            DensityFunction continents,
            DensityFunction erosion,
            DensityFunction ridges,
            DensityFunction ridgesFolded,
            HolderLookup.RegistryLookup<DensityFunction> densityLookup,
            HolderLookup.RegistryLookup<NormalNoise.NoiseParameters> noiseLookup
    ) {
        DensityFunctions.Spline.Coordinate continentsCoordinate =
                coordinate(continents);
        DensityFunctions.Spline.Coordinate erosionCoordinate =
                coordinate(erosion);
        DensityFunctions.Spline.Coordinate ridgesCoordinate =
                coordinate(ridges);
        DensityFunctions.Spline.Coordinate ridgesFoldedCoordinate =
                coordinate(ridgesFolded);

        DensityFunction offset = DensityFunctions.flatCache(
                DensityFunctions.cache2d(
                        DensityFunctions.add(
                                DensityFunctions.constant(NoiseRouterData.GLOBAL_OFFSET),
                                DensityFunctions.spline(
                                        TerrainProvider.overworldOffset(
                                                continentsCoordinate,
                                                erosionCoordinate,
                                                ridgesFoldedCoordinate,
                                                false
                                        )
                                )
                        )
                )
        );

        DensityFunction factor = DensityFunctions.flatCache(
                DensityFunctions.cache2d(
                        DensityFunctions.spline(
                                TerrainProvider.overworldFactor(
                                        continentsCoordinate,
                                        erosionCoordinate,
                                        ridgesCoordinate,
                                        ridgesFoldedCoordinate,
                                        false
                                )
                        )
                )
        );

        DensityFunction jaggedness = DensityFunctions.flatCache(
                DensityFunctions.cache2d(
                        DensityFunctions.spline(
                                TerrainProvider.overworldJaggedness(
                                        continentsCoordinate,
                                        erosionCoordinate,
                                        ridgesCoordinate,
                                        ridgesFoldedCoordinate,
                                        false
                                )
                        )
                )
        );

        DensityFunction depth = DensityFunctions.add(
                DensityFunctions.yClampedGradient(
                        -64,
                        320,
                        1.5,
                        -1.5
                ),
                offset
        );

        Holder<NormalNoise.NoiseParameters> jaggedNoiseParameters =
                noiseLookup.getOrThrow(Noises.JAGGED);

        DensityFunction jaggedNoise = DensityFunctions.noise(
                jaggedNoiseParameters,
                1500.0,
                0.0
        ).halfNegative();

        DensityFunction base3dNoise = densityLookup.getOrThrow(
                BASE_3D_NOISE
        ).value();

        DensityFunction slopedCheese = DensityFunctions.add(
                DensityFunctions.mul(
                        DensityFunctions.constant(4.0),
                        DensityFunctions.mul(
                                DensityFunctions.add(
                                        depth,
                                        DensityFunctions.mul(
                                                jaggedness,
                                                jaggedNoise
                                        )
                                ),
                                factor
                        ).quarterNegative()
                ),
                base3dNoise
        );

        return new TerrainFunctions(
                offset,
                factor,
                jaggedness,
                depth,
                slopedCheese
        );
    }

    private static DensityFunctions.Spline.Coordinate coordinate(
            DensityFunction function
    ) {
        return new DensityFunctions.Spline.Coordinate(
                Holder.direct(function)
        );
    }

    private static DensityFunction unwrap(DensityFunction function) {
        if (function instanceof DensityFunctions.HolderHolder holderHolder) {
            return holderHolder.function().value();
        }
        return function;
    }

    private static ResourceKey<DensityFunction> densityKey(String path) {
        return ResourceKey.create(
                Registries.DENSITY_FUNCTION,
                Identifier.fromNamespaceAndPath("minecraft", path)
        );
    }

    private record TerrainFunctions(
            DensityFunction offset,
            DensityFunction factor,
            DensityFunction jaggedness,
            DensityFunction depth,
            DensityFunction slopedCheese
    ) {
    }

    private static final class OverrideDensityGetter
            implements HolderGetter<DensityFunction> {

        private final HolderGetter<DensityFunction> delegate;
        private final Map<ResourceKey<DensityFunction>, Holder.Reference<DensityFunction>> overrides;

        private OverrideDensityGetter(
                HolderGetter<DensityFunction> delegate,
                Map<ResourceKey<DensityFunction>, DensityFunction> replacements
        ) {
            this.delegate = delegate;

            Map<ResourceKey<DensityFunction>, Holder.Reference<DensityFunction>> prepared =
                    new LinkedHashMap<>();

            replacements.forEach((key, value) ->
                    prepared.put(key, new RuntimeReference<>(key, value))
            );

            this.overrides = Map.copyOf(prepared);
        }

        @Override
        public Optional<Holder.Reference<DensityFunction>> get(
                ResourceKey<DensityFunction> key
        ) {
            Holder.Reference<DensityFunction> override = overrides.get(key);
            if (override != null) {
                return Optional.of(override);
            }

            return delegate.get(key);
        }

        @Override
        public Optional<HolderSet.Named<DensityFunction>> get(
                TagKey<DensityFunction> tag
        ) {
            return delegate.get(tag);
        }
    }

    private static final class RuntimeReference<T> extends Holder.Reference<T> {

        private RuntimeReference(ResourceKey<T> key, T value) {
            super(
                    Type.STAND_ALONE,
                    new RuntimeOwner<>(),
                    key,
                    value
            );
        }
    }

    private static final class RuntimeOwner<T> implements HolderOwner<T> {
    }
}
