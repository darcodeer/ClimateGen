package me.darcode.climategen.nms;

import com.google.common.collect.ImmutableList;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.Lifecycle;
import io.papermc.paper.world.PaperWorldLoader;
import me.darcode.climategen.island.GLIslandField;
import me.darcode.climategen.world.GLWorldGenSettings;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.dedicated.DedicatedServerProperties;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.ai.village.VillageSiege;
import net.minecraft.world.entity.npc.CatSpawner;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTraderSpawner;
import net.minecraft.world.level.CustomSpawner;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.PatrolSpawner;
import net.minecraft.world.level.levelgen.PhantomSpawner;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.storage.LevelDataAndDimensions;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.minecraft.world.level.validation.ContentValidationException;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.craftbukkit.CraftServer;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class GLNmsWorldFactory {

    public static final String BUILD = "6.41";

    private static final int PROBE_X = (int) Math.floor(
            GLWorldGenSettings.ISLAND_MAX_RADIUS
                    + GLWorldGenSettings.OCEAN_MARGIN * 0.5
    );
    private static final int PROBE_Z = 0;
    private static final int MAX_EXPECTED_OCEAN_SURFACE_Y = 70;
    private static final int SEA_LEVEL = 63;
    private final GLNoiseRouterFactory noiseRouterFactory;
    private final ConcurrentMap<String, GLWorldGenStatus> statuses = new ConcurrentHashMap<>();

    public GLNmsWorldFactory(GLIslandField islandField) {
        this.noiseRouterFactory = new GLNoiseRouterFactory(islandField);
    }

    public Optional<GLWorldGenStatus> status(String worldName) {
        return Optional.ofNullable(statuses.get(worldName.toLowerCase(Locale.ROOT)));
    }

    public World createOrLoad(String name, long requestedSeed) {
        CraftServer craftServer = (CraftServer) Bukkit.getServer();
        DedicatedServer server = craftServer.getServer();

        if (!server.getAllLevels().iterator().hasNext()) {
            throw new IllegalStateException("Дополнительный мир нельзя создать до загрузки основного мира");
        }

        GLStructureBiomeTagPatcher.allowOceanMonumentsInAllOceans(server.registryAccess());

        LevelStorageSource.LevelStorageAccess storage = openStorage(craftServer, name);
        boolean success = false;

        try {
            WorldLoader.DataLoadContext context = server.worldLoaderContext;
            RegistryAccess.Frozen registryAccess = context.datapackDimensions();
            Registry<LevelStem> stemRegistry = registryAccess.lookupOrThrow(Registries.LEVEL_STEM);

            PrimaryLevelData primaryLevelData;
            Dynamic<?> dataTag = PaperWorldLoader.getLevelData(storage).dataTag();
            if (dataTag != null) {
                LevelDataAndDimensions loaded = LevelStorageSource.getLevelDataAndDimensions(
                        dataTag,
                        context.dataConfiguration(),
                        stemRegistry,
                        context.datapackWorldgen()
                );
                primaryLevelData = (PrimaryLevelData) loaded.worldData();
                registryAccess = loaded.dimensions().dimensionsRegistryAccess();
            } else {
                WorldOptions worldOptions = new WorldOptions(requestedSeed, true, false);
                LevelSettings levelSettings = new LevelSettings(
                        name,
                        toNmsGameType(craftServer.getDefaultGameMode()),
                        false,
                        Difficulty.EASY,
                        false,
                        new GameRules(context.dataConfiguration().enabledFeatures()),
                        context.dataConfiguration()
                );

                DedicatedServerProperties.WorldDimensionData properties =
                        new DedicatedServerProperties.WorldDimensionData(GsonHelper.parse("{}"), "normal");
                WorldDimensions worldDimensions = properties.create(context.datapackWorldgen());
                WorldDimensions.Complete complete = worldDimensions.bake(stemRegistry);
                Lifecycle lifecycle = complete.lifecycle().add(context.datapackWorldgen().allRegistriesLifecycle());

                primaryLevelData = new PrimaryLevelData(
                        levelSettings,
                        worldOptions,
                        complete.specialWorldProperty(),
                        lifecycle
                );
                registryAccess = complete.dimensionsRegistryAccess();
            }

            stemRegistry = registryAccess.lookupOrThrow(Registries.LEVEL_STEM);
            primaryLevelData.customDimensions = stemRegistry;
            primaryLevelData.checkName(name);
            primaryLevelData.setModdedInfo(
                    server.getServerModName(),
                    server.getModdedStatus().shouldReportAsModified()
            );

            LevelStem vanillaStem = stemRegistry.getValue(LevelStem.OVERWORLD);
            if (vanillaStem == null) {
                throw new IllegalStateException("В registry отсутствует vanilla Overworld LevelStem");
            }

            long actualSeed = primaryLevelData.worldGenOptions().seed();
            GLWorldGenProbe probe = new GLWorldGenProbe();
            HolderLookup.RegistryLookup<DensityFunction> densityLookup =
                    context.datapackWorldgen().lookupOrThrow(Registries.DENSITY_FUNCTION);
            HolderLookup.RegistryLookup<NormalNoise.NoiseParameters> noiseLookup =
                    context.datapackWorldgen().lookupOrThrow(Registries.NOISE);
            HolderLookup.RegistryLookup<Biome> biomeLookup =
                    context.datapackWorldgen().lookupOrThrow(Registries.BIOME);
            LevelStem customStem = noiseRouterFactory.create(
                    vanillaStem,
                    densityLookup,
                    noiseLookup,
                    biomeLookup,
                    actualSeed,
                    probe
            );
            long biomeSeed = BiomeManager.obfuscateSeed(actualSeed);

            List<CustomSpawner> spawners = ImmutableList.of(
                    new PhantomSpawner(),
                    new PatrolSpawner(),
                    new CatSpawner(),
                    new VillageSiege(),
                    new WanderingTraderSpawner(primaryLevelData)
            );

            ResourceKey<net.minecraft.world.level.Level> dimensionKey = ResourceKey.create(
                    Registries.DIMENSION,
                    Identifier.fromNamespaceAndPath("climategen", name.toLowerCase(Locale.ROOT))
            );

            ServerLevel serverLevel = new ServerLevel(
                    server,
                    server.executor,
                    storage,
                    primaryLevelData,
                    dimensionKey,
                    customStem,
                    primaryLevelData.isDebugWorld(),
                    biomeSeed,
                    spawners,
                    true,
                    server.overworld().getRandomSequences(),
                    World.Environment.NORMAL,
                    null,
                    null
            );

            GLWorldGenStatus status = verifyGenerator(name, serverLevel, customStem, probe);
            statuses.put(name.toLowerCase(Locale.ROOT), status);

            if (!status.healthy()) {
                throw new IllegalStateException(
                        "ClimateGen self-check не пройден - мир не будет зарегистрирован"
                );
            }

            World bukkitWorld = serverLevel.getWorld();
            if (craftServer.getWorld(name) == null) {
                craftServer.addWorld(bukkitWorld);
            }
            if (craftServer.getWorld(name) == null) {
                throw new IllegalStateException("Paper не зарегистрировал мир " + name);
            }

            server.addLevel(serverLevel);
            server.initWorld(serverLevel, primaryLevelData, primaryLevelData.worldGenOptions());
            serverLevel.setSpawnSettings(true);
            server.prepareLevel(serverLevel);

            success = true;
            return bukkitWorld;
        } finally {
            if (!success) {
                try {
                    storage.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private GLWorldGenStatus verifyGenerator(
            String worldName,
            ServerLevel serverLevel,
            LevelStem customStem,
            GLWorldGenProbe probe
    ) {
        ChunkGenerator expectedGenerator = customStem.generator();
        ChunkGenerator actualGenerator = serverLevel.getChunkSource().getGenerator();
        boolean attached = actualGenerator == expectedGenerator;

        if (!attached) {
            throw new IllegalStateException(
                    "ClimateGen NMS generator не подключён к ServerLevel"
            );
        }

        int surfaceY = actualGenerator.getBaseHeight(
                PROBE_X,
                PROBE_Z,
                Heightmap.Types.WORLD_SURFACE_WG,
                serverLevel,
                serverLevel.getChunkSource().randomState()
        );
        int oceanFloorY = actualGenerator.getBaseHeight(
                PROBE_X,
                PROBE_Z,
                Heightmap.Types.OCEAN_FLOOR_WG,
                serverLevel,
                serverLevel.getChunkSource().randomState()
        );

        GLWorldGenProbe.Sample sample = probe.lastSample();
        long calls = probe.continentalnessCalls();
        probe.freeze();

        double vanillaContinentalness = sample == null ? Double.NaN : sample.vanillaValue();
        double finalContinentalness = sample == null ? Double.NaN : sample.finalValue();

        GLWorldGenStatus status = new GLWorldGenStatus(
                BUILD,
                actualGenerator.getClass().getName(),
                true,
                calls,
                surfaceY,
                oceanFloorY,
                PROBE_X,
                PROBE_Z,
                vanillaContinentalness,
                finalContinentalness
        );

        statuses.put(worldName.toLowerCase(Locale.ROOT), status);

        if (calls == 0) {
            throw new IllegalStateException(
                    "ClimateGen custom continentalness не участвует в NoiseRouter"
            );
        }

        if (surfaceY > MAX_EXPECTED_OCEAN_SURFACE_Y || oceanFloorY >= SEA_LEVEL) {
            throw new IllegalStateException(
                    "ClimateGen ocean probe провален - X " + PROBE_X
                            + " Z " + PROBE_Z
                            + " surface Y " + surfaceY
                            + " floor Y " + oceanFloorY
                            + " vanilla C " + vanillaContinentalness
                            + " final C " + finalContinentalness
            );
        }

        return status;
    }

    private static GameType toNmsGameType(GameMode gameMode) {
        return switch (gameMode) {
            case SURVIVAL -> GameType.SURVIVAL;
            case CREATIVE -> GameType.CREATIVE;
            case ADVENTURE -> GameType.ADVENTURE;
            case SPECTATOR -> GameType.SPECTATOR;
        };
    }

    private static LevelStorageSource.LevelStorageAccess openStorage(CraftServer server, String name) {
        try {
            return LevelStorageSource.createDefault(server.getWorldContainer().toPath())
                    .validateAndCreateAccess(name, LevelStem.OVERWORLD);
        } catch (IOException | ContentValidationException exception) {
            throw new IllegalStateException("Не удалось открыть папку мира " + name, exception);
        }
    }
}
