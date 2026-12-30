package me.darcode.climategen.debug;

import com.mojang.datafixers.util.Pair;
import me.darcode.climategen.ClimateGenPlugin;
import me.darcode.climategen.world.GLWorldGenSettings;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import org.bukkit.World;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.CraftWorld;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

public final class GLBiomeRenderService {

    public enum RenderMode {
        VANILLA,
        RESULT,
        CLIMATE,
        COMPARE;

        public static RenderMode from(String value) {
            return switch (value.toLowerCase(Locale.ROOT)) {
                case "vanilla" -> VANILLA;
                case "result" -> RESULT;
                case "climate" -> CLIMATE;
                case "compare" -> COMPARE;
                default -> null;
            };
        }
    }

    private static final int IMAGE_SIZE = 1024;
    private static final int SURFACE_QUART_Y = 16;

    private final GLBiomeColors biomeColors = new GLBiomeColors();

    private final ClimateGenPlugin plugin;

    public GLBiomeRenderService(ClimateGenPlugin plugin) {
        this.plugin = plugin;
    }

    public CompletableFuture<List<Path>> renderAsync(World world, RenderMode mode) {
        CompletableFuture<List<Path>> result = new CompletableFuture<>();
        try {
            if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("Подготовка рендера должна выполняться в потоке сервера");
            GLRenderContext context = snapshot(world);
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    result.complete(render(context, mode));
                } catch (IOException | RuntimeException exception) {
                    result.completeExceptionally(exception);
                }
            });
        } catch (RuntimeException exception) {
            result.completeExceptionally(exception);
        }
        return result;
    }

    private GLRenderContext snapshot(World world) {
        CraftWorld craftWorld = (CraftWorld) world;
        net.minecraft.server.level.ServerLevel serverLevel = craftWorld.getHandle();

        RandomState resultRandomState = serverLevel.getChunkSource().randomState();
        Climate.Sampler resultSampler = resultRandomState.sampler();
        BiomeSource resultSource = serverLevel.getChunkSource().getGenerator().getBiomeSource();

        HolderLookup.RegistryLookup<Biome> biomeLookup = serverLevel.registryAccess().lookupOrThrow(Registries.BIOME);
        BiomeSource vanillaSource = createVanillaSource(biomeLookup);
        RandomState vanillaRandomState = RandomState.create(
                serverLevel.registryAccess(),
                NoiseGeneratorSettings.OVERWORLD,
                world.getSeed()
        );
        Climate.Sampler vanillaSampler = vanillaRandomState.sampler();

        return new GLRenderContext(world.getName(), resultSource, resultSampler,
                vanillaSource, vanillaSampler);
    }

    private record GLRenderContext(String worldName, BiomeSource resultSource,
                                   Climate.Sampler resultSampler, BiomeSource vanillaSource,
                                   Climate.Sampler vanillaSampler) { }

    private List<Path> render(GLRenderContext context, RenderMode mode) throws IOException {
        BiomeSource resultSource = context.resultSource();
        Climate.Sampler resultSampler = context.resultSampler();
        BiomeSource vanillaSource = context.vanillaSource();
        Climate.Sampler vanillaSampler = context.vanillaSampler();
        Path directory = plugin.getDataFolder().toPath().resolve("previews");
        Files.createDirectories(directory);

        List<Path> outputs = new ArrayList<>();

        if (mode == RenderMode.VANILLA) {
            Path path = directory.resolve(context.worldName() + "-vanilla-biomes.png");
            writeImage(path, renderBiomeImage(vanillaSource, vanillaSampler));
            outputs.add(path);
            return outputs;
        }

        if (mode == RenderMode.RESULT) {
            Path path = directory.resolve(context.worldName() + "-result-biomes.png");
            writeImage(path, renderBiomeImage(resultSource, resultSampler));
            outputs.add(path);
            return outputs;
        }

        if (mode == RenderMode.CLIMATE) {
            Path path = directory.resolve(context.worldName() + "-climate.png");
            writeImage(path, renderClimateImage(resultSampler));
            outputs.add(path);
            return outputs;
        }

        Path vanillaPath = directory.resolve(context.worldName() + "-vanilla-biomes.png");
        Path resultPath = directory.resolve(context.worldName() + "-result-biomes.png");
        Path climatePath = directory.resolve(context.worldName() + "-climate.png");
        Path comparePath = directory.resolve(context.worldName() + "-compare.png");

        BufferedImage vanillaImage = renderBiomeImage(vanillaSource, vanillaSampler);
        BufferedImage resultImage = renderBiomeImage(resultSource, resultSampler);
        BufferedImage climateImage = renderClimateImage(resultSampler);
        BufferedImage compareImage = composeCompare(vanillaImage, resultImage, climateImage);

        writeImage(vanillaPath, vanillaImage);
        writeImage(resultPath, resultImage);
        writeImage(climatePath, climateImage);
        writeImage(comparePath, compareImage);

        outputs.add(comparePath);
        outputs.add(vanillaPath);
        outputs.add(resultPath);
        outputs.add(climatePath);
        return outputs;
    }

    private BufferedImage renderBiomeImage(
            BiomeSource source,
            Climate.Sampler sampler
    ) {
        BufferedImage image = new BufferedImage(
                IMAGE_SIZE,
                IMAGE_SIZE,
                BufferedImage.TYPE_INT_RGB
        );

        paintBiomePixels(image, source, sampler);
        return image;
    }

    private BufferedImage renderClimateImage(
            Climate.Sampler sampler
    ) {
        BufferedImage image = new BufferedImage(
                IMAGE_SIZE,
                IMAGE_SIZE,
                BufferedImage.TYPE_INT_RGB
        );

        double blocksPerPixel = GLWorldGenSettings.WORLD_SIZE / IMAGE_SIZE;

        for (int pixelZ = 0; pixelZ < IMAGE_SIZE; pixelZ++) {
            double worldZ = -GLWorldGenSettings.WORLD_RADIUS + (pixelZ + 0.5) * blocksPerPixel;
            int blockZ = (int) Math.floor(worldZ);
            int quartZ = blockZ >> 2;

            for (int pixelX = 0; pixelX < IMAGE_SIZE; pixelX++) {
                double worldX = -GLWorldGenSettings.WORLD_RADIUS + (pixelX + 0.5) * blocksPerPixel;
                int blockX = (int) Math.floor(worldX);
                int quartX = blockX >> 2;

                Climate.TargetPoint point = sampler.sample(
                        quartX,
                        SURFACE_QUART_Y,
                        quartZ
                );

                double temperature = normalizeClimateAxis(
                        Climate.unquantizeCoord(point.temperature())
                );
                double humidity = normalizeClimateAxis(
                        Climate.unquantizeCoord(point.humidity())
                );

                image.setRGB(
                        pixelX,
                        pixelZ,
                        climateColor(temperature, humidity)
                );
            }
        }

        return image;
    }

    private void paintBiomePixels(
            BufferedImage image,
            BiomeSource source,
            Climate.Sampler sampler
    ) {
        double blocksPerPixel = GLWorldGenSettings.WORLD_SIZE / IMAGE_SIZE;

        for (int pixelZ = 0; pixelZ < IMAGE_SIZE; pixelZ++) {
            double worldZ = -GLWorldGenSettings.WORLD_RADIUS + (pixelZ + 0.5) * blocksPerPixel;
            int blockZ = (int) Math.floor(worldZ);
            int quartZ = blockZ >> 2;

            for (int pixelX = 0; pixelX < IMAGE_SIZE; pixelX++) {
                double worldX = -GLWorldGenSettings.WORLD_RADIUS + (pixelX + 0.5) * blocksPerPixel;
                int blockX = (int) Math.floor(worldX);
                int quartX = blockX >> 2;

                Holder<Biome> holder = source.getNoiseBiome(quartX, SURFACE_QUART_Y, quartZ, sampler);
                image.setRGB(pixelX, pixelZ, biomeColors.color(holder, blockX, blockZ));
            }
        }
    }

    private BiomeSource createVanillaSource(HolderLookup.RegistryLookup<Biome> biomeLookup) {
        Climate.ParameterList<ResourceKey<Biome>> parameters = MultiNoiseBiomeSourceParameterList.knownPresets().get(
                MultiNoiseBiomeSourceParameterList.Preset.OVERWORLD
        );

        if (parameters == null) {
            throw new IllegalStateException("Не найден vanilla preset OVERWORLD");
        }

        List<Pair<Climate.ParameterPoint, Holder<Biome>>> entries = new ArrayList<>();
        for (Pair<Climate.ParameterPoint, ResourceKey<Biome>> entry : parameters.values()) {
            entries.add(Pair.of(entry.getFirst(), biomeLookup.getOrThrow(entry.getSecond())));
        }
        return MultiNoiseBiomeSource.createFromList(new Climate.ParameterList<>(entries));
    }

    private BufferedImage composeCompare(
            BufferedImage vanilla,
            BufferedImage result,
            BufferedImage climate
    ) {
        BufferedImage image = new BufferedImage(
                vanilla.getWidth() + result.getWidth() + climate.getWidth(),
                IMAGE_SIZE,
                BufferedImage.TYPE_INT_RGB
        );
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.drawImage(vanilla, 0, 0, null);
            graphics.drawImage(result, vanilla.getWidth(), 0, null);
            graphics.drawImage(climate, vanilla.getWidth() + result.getWidth(), 0, null);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private double normalizeClimateAxis(double value) {
        return Math.max(0.0, Math.min(1.0, (value + 1.0) * 0.5));
    }

    private int climateColor(double temperature, double humidity) {
        float t = (float) Math.max(0.0, Math.min(1.0, temperature));
        float h = (float) Math.max(0.0, Math.min(1.0, humidity));

        float hue = 0.62f - t * 0.50f;
        float saturation = 0.38f + h * 0.46f;
        float brightness = 0.58f + t * 0.24f;

        return Color.HSBtoRGB(
                hue,
                Math.min(saturation, 0.92f),
                Math.min(brightness, 0.92f)
        );
    }

    private void writeImage(Path path, BufferedImage image) throws IOException {
        ImageIO.write(image, "png", path.toFile());
    }

}
