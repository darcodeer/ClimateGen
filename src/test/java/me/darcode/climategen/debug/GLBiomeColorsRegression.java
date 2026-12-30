package me.darcode.climategen.debug;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.GrassColor;
import net.minecraft.world.level.biome.Biomes;

import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;

public final class GLBiomeColorsRegression {
    private static int checks;

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var lookup = VanillaRegistries.createLookup();
        var registry = lookup.lookupOrThrow(Registries.BIOME);
        var bindTags = net.minecraft.core.Holder.Reference.class.getDeclaredMethod("bindTags", java.util.Collection.class);
        bindTags.setAccessible(true);
        for (var holder : registry.listElements().toList()) {
            String name = holder.key().identifier().getPath();
            var tags = new java.util.ArrayList<net.minecraft.tags.TagKey<net.minecraft.world.level.biome.Biome>>();
            if (name.contains("ocean")) tags.add(net.minecraft.tags.BiomeTags.IS_OCEAN);
            if (name.equals("river") || name.equals("frozen_river")) tags.add(net.minecraft.tags.BiomeTags.IS_RIVER);
            bindTags.invoke(holder, tags);
        }
        var colors = new GLBiomeColors();
        try (var input = GLBiomeColors.class.getResourceAsStream("/render/grass.png")) {
            var image = ImageIO.read(input);
            GrassColor.init(image.getRGB(0, 0, 256, 256, null, 0, 256));
        }
        for (var key : new net.minecraft.resources.ResourceKey[]{Biomes.PLAINS, Biomes.FOREST,
                Biomes.SAVANNA, Biomes.JUNGLE, Biomes.SWAMP, Biomes.DARK_FOREST, Biomes.PALE_GARDEN,
                Biomes.MANGROVE_SWAMP, Biomes.CHERRY_GROVE}) {
            @SuppressWarnings("unchecked") var holder = registry.getOrThrow(key);
            var biome = (net.minecraft.world.level.biome.Biome) holder.value();
            for (int x : new int[]{-1000, 0, 777}) {
                check((colors.grassColor(biome, x, 100) & 0xFFFFFF) == (biome.getGrassColor(x, 100) & 0xFFFFFF),
                        "grass tint must exactly match Minecraft for " + key);
            }
        }
        var image = new java.awt.image.BufferedImage(9 * 96, 160, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        String[] names = {"PLAINS", "FOREST", "SAVANNA", "JUNGLE", "SWAMP", "DESERT", "SNOWY_PLAINS", "OCEAN", "PALE_GARDEN"};
        for (int i = 0; i < names.length; i++) {
            var key = net.minecraft.resources.ResourceKey.create(Registries.BIOME,
                    net.minecraft.resources.Identifier.withDefaultNamespace(names[i].toLowerCase(java.util.Locale.ROOT)));
            graphics.setColor(new java.awt.Color(colors.color(registry.getOrThrow(key), 0, 0)));
            graphics.fillRect(i * 96, 0, 96, 128);
            graphics.setColor(java.awt.Color.WHITE);
            graphics.drawString(names[i], i * 96 + 2, 145);
        }
        graphics.dispose();
        Path output = Path.of("build/reports/biome-colors.png");
        Files.createDirectories(output.getParent());
        ImageIO.write(image, "png", output.toFile());
        renderIsland(lookup, colors);
        var preset = net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList.knownPresets()
                .get(net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList.Preset.OVERWORLD);
        var overworld = preset.values().stream().map(entry -> entry.getSecond()).collect(java.util.stream.Collectors.toSet());
        var uniqueColors = overworld.stream().map(key -> colors.color(registry.getOrThrow(key), 0, 0))
                .collect(java.util.stream.Collectors.toSet());
        check(overworld.size() == 54, "vanilla Overworld must contain 54 biomes");
        check(uniqueColors.size() == 54, "all 54 Overworld biomes must have distinct render colors");
        var paletteField = GLBiomeColors.class.getDeclaredField("OVERWORLD_COLORS");
        paletteField.setAccessible(true);
        var palette = (java.util.Map<?, ?>) paletteField.get(null);
        check(palette.keySet().equals(overworld), "palette must exactly cover vanilla Overworld biomes");
        for (var key : overworld) {
            int expected = colors.color(registry.getOrThrow(key), 0, 0);
            for (int x : new int[]{-10000, -777, 10000}) {
                check(colors.color(registry.getOrThrow(key), x, -x) == expected,
                        "each biome must keep its own fixed color at every position: " + key);
            }
        }
        String counts = "Overworld biomes: " + overworld.size() + "\nUnique render colors at (0,0): " + uniqueColors.size() + "\n";
        Files.writeString(Path.of("build/reports/overworld-biome-colors.txt"), counts);
        System.out.print(counts);
        Files.writeString(Path.of("build/reports/biome-colors-checks.txt"), "Passed biome color checks: " + checks + "\n");
        System.out.println("Passed biome color checks: " + checks);
    }

    private static void renderIsland(net.minecraft.core.HolderLookup.Provider lookup, GLBiomeColors colors) throws Exception {
        var biomes = lookup.lookupOrThrow(Registries.BIOME);
        var settings = lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.OVERWORLD);
        var source = me.darcode.climategen.nms.GLVanillaBiomeSourceFactory.createClimateSeparated(biomes);
        var vanilla = new net.minecraft.world.level.dimension.LevelStem(
                lookup.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(net.minecraft.world.level.dimension.BuiltinDimensionTypes.OVERWORLD),
                new net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator(source, settings));
        long seed = -371531679582493001L;
        var factory = new me.darcode.climategen.nms.GLNoiseRouterFactory(new me.darcode.climategen.island.GLIslandField());
        Class<?> probeType = Class.forName("me.darcode.climategen.nms.GLWorldGenProbe");
        var constructor = probeType.getDeclaredConstructor();
        constructor.setAccessible(true);
        var create = factory.getClass().getMethod("create", net.minecraft.world.level.dimension.LevelStem.class,
                net.minecraft.core.HolderLookup.RegistryLookup.class, net.minecraft.core.HolderLookup.RegistryLookup.class,
                net.minecraft.core.HolderLookup.RegistryLookup.class, long.class, probeType);
        var stem = (net.minecraft.world.level.dimension.LevelStem) create.invoke(factory, vanilla,
                lookup.lookupOrThrow(Registries.DENSITY_FUNCTION), lookup.lookupOrThrow(Registries.NOISE), biomes, seed, constructor.newInstance());
        var generator = (net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator) stem.generator();
        var sampler = net.minecraft.world.level.levelgen.RandomState.create(generator.generatorSettings().value(),
                lookup.lookupOrThrow(Registries.NOISE), seed).sampler();
        var renderer = new GLBiomeRenderService(null);
        var method = GLBiomeRenderService.class.getDeclaredMethod("renderBiomeImage", net.minecraft.world.level.biome.BiomeSource.class,
                net.minecraft.world.level.biome.Climate.Sampler.class);
        method.setAccessible(true);
        var rendered = (java.awt.image.BufferedImage) method.invoke(renderer, generator.getBiomeSource(), sampler);
        check(rendered.getWidth() == 1024 && rendered.getHeight() == 1024, "island image contains only the 1024 by 1024 map");
        for (int[] point : new int[][]{{900, 20}, {850, 200}, {750, 300}, {512, 512}, {0, 0}, {1023, 1023}}) {
            double blocksPerPixel = me.darcode.climategen.world.GLWorldGenSettings.WORLD_SIZE / 1024;
            int blockX = (int) Math.floor(-me.darcode.climategen.world.GLWorldGenSettings.WORLD_RADIUS + (point[0] + 0.5) * blocksPerPixel);
            int blockZ = (int) Math.floor(-me.darcode.climategen.world.GLWorldGenSettings.WORLD_RADIUS + (point[1] + 0.5) * blocksPerPixel);
            var biome = generator.getBiomeSource().getNoiseBiome(blockX >> 2, 16, blockZ >> 2, sampler);
            check((rendered.getRGB(point[0], point[1]) & 0xFFFFFF) == (colors.color(biome, blockX, blockZ) & 0xFFFFFF),
                    "every checked map pixel is biome color without overlays");
        }
        ImageIO.write(rendered, "png", Path.of("build/reports/" + seed + "-result-biomes.png").toFile());
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}
