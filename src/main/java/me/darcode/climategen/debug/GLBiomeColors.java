package me.darcode.climategen.debug;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ColorMapColorUtil;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.material.MapColor;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/** Stable distinct Overworld biome colors with a natural-color fallback for other biomes. */
public final class GLBiomeColors {
    private final int[] grassColors;

    public GLBiomeColors() {
        try (InputStream input = GLBiomeColors.class.getResourceAsStream("/render/grass.png")) {
            if (input == null) throw new IOException("Отсутствует vanilla colormap травы");
            BufferedImage image = ImageIO.read(input);
            if (image == null || image.getWidth() != 256 || image.getHeight() != 256) {
                throw new IOException("Некорректная vanilla colormap травы");
            }
            grassColors = image.getRGB(0, 0, 256, 256, null, 0, 256);
        } catch (IOException exception) {
            throw new IllegalStateException("Не удалось загрузить цвета травы Minecraft", exception);
        }
    }

    // Each vanilla Overworld biome has one coordinate-independent render color.
    private static final Map<ResourceKey<Biome>, Integer> OVERWORLD_COLORS = Map.ofEntries(
            Map.entry(Biomes.PLAINS, 0x91BD59),
            Map.entry(Biomes.SUNFLOWER_PLAINS, 0xB5CF55),
            Map.entry(Biomes.SNOWY_PLAINS, 0xFFFFFF),
            Map.entry(Biomes.ICE_SPIKES, 0x91D6F0),
            Map.entry(Biomes.DESERT, 0xFAE5A5),
            Map.entry(Biomes.SWAMP, 0x617B35),
            Map.entry(Biomes.MANGROVE_SWAMP, 0x365C45),
            Map.entry(Biomes.FOREST, 0x79A844),
            Map.entry(Biomes.FLOWER_FOREST, 0xA5C96B),
            Map.entry(Biomes.BIRCH_FOREST, 0x88BB67),
            Map.entry(Biomes.DARK_FOREST, 0x3D662B),
            Map.entry(Biomes.PALE_GARDEN, 0xA9B3A0),
            Map.entry(Biomes.OLD_GROWTH_BIRCH_FOREST, 0x6D9956),
            Map.entry(Biomes.OLD_GROWTH_PINE_TAIGA, 0x56754A),
            Map.entry(Biomes.OLD_GROWTH_SPRUCE_TAIGA, 0x3C634F),
            Map.entry(Biomes.TAIGA, 0x86B783),
            Map.entry(Biomes.SNOWY_TAIGA, 0xB8D9CE),
            Map.entry(Biomes.SAVANNA, 0xBFB755),
            Map.entry(Biomes.SAVANNA_PLATEAU, 0xA39743),
            Map.entry(Biomes.WINDSWEPT_SAVANNA, 0xD2BC78),
            Map.entry(Biomes.WINDSWEPT_FOREST, 0x5B895F),
            Map.entry(Biomes.WINDSWEPT_HILLS, 0x809477),
            Map.entry(Biomes.WINDSWEPT_GRAVELLY_HILLS, 0x939390),
            Map.entry(Biomes.JUNGLE, 0x59C93C),
            Map.entry(Biomes.SPARSE_JUNGLE, 0x83D65B),
            Map.entry(Biomes.BAMBOO_JUNGLE, 0x329447),
            Map.entry(Biomes.BADLANDS, 0xD88338),
            Map.entry(Biomes.WOODED_BADLANDS, 0x956538),
            Map.entry(Biomes.ERODED_BADLANDS, 0xEFAB60),
            Map.entry(Biomes.MEADOW, 0x9DD29B),
            Map.entry(Biomes.CHERRY_GROVE, 0xE6A8C5),
            Map.entry(Biomes.GROVE, 0xD9E5DD),
            Map.entry(Biomes.SNOWY_SLOPES, 0xD3E8F5),
            Map.entry(Biomes.FROZEN_PEAKS, 0xB9CFED),
            Map.entry(Biomes.JAGGED_PEAKS, 0xE4E1D3),
            Map.entry(Biomes.STONY_PEAKS, 0xA5A58C),
            Map.entry(Biomes.RIVER, 0x397FEF),
            Map.entry(Biomes.FROZEN_RIVER, 0x7DB7DC),
            Map.entry(Biomes.BEACH, 0xECE6B0),
            Map.entry(Biomes.SNOWY_BEACH, 0xE3F5F0),
            Map.entry(Biomes.STONY_SHORE, 0x707D87),
            Map.entry(Biomes.WARM_OCEAN, 0x43D5EE),
            Map.entry(Biomes.LUKEWARM_OCEAN, 0x45A7D9),
            Map.entry(Biomes.DEEP_LUKEWARM_OCEAN, 0x267DA8),
            Map.entry(Biomes.OCEAN, 0x3F76E4),
            Map.entry(Biomes.DEEP_OCEAN, 0x284DA1),
            Map.entry(Biomes.COLD_OCEAN, 0x4054B0),
            Map.entry(Biomes.DEEP_COLD_OCEAN, 0x29356D),
            Map.entry(Biomes.FROZEN_OCEAN, 0xA0A0FF),
            Map.entry(Biomes.DEEP_FROZEN_OCEAN, 0x737FC4),
            Map.entry(Biomes.MUSHROOM_FIELDS, 0x9865AA),
            Map.entry(Biomes.DRIPSTONE_CAVES, 0xA98C72),
            Map.entry(Biomes.LUSH_CAVES, 0x38AD6C),
            Map.entry(Biomes.DEEP_DARK, 0x163B40)
    );

    private static final Map<ResourceKey<Biome>, MapColor> SURFACES = Map.ofEntries(
            Map.entry(Biomes.DESERT, MapColor.SAND),
            Map.entry(Biomes.BEACH, MapColor.SAND),
            Map.entry(Biomes.BADLANDS, MapColor.COLOR_ORANGE),
            Map.entry(Biomes.ERODED_BADLANDS, MapColor.COLOR_ORANGE),
            Map.entry(Biomes.STONY_SHORE, MapColor.STONE),
            Map.entry(Biomes.STONY_PEAKS, MapColor.STONE),
            Map.entry(Biomes.WINDSWEPT_GRAVELLY_HILLS, MapColor.STONE),
            Map.entry(Biomes.SNOWY_PLAINS, MapColor.SNOW),
            Map.entry(Biomes.SNOWY_TAIGA, MapColor.SNOW),
            Map.entry(Biomes.SNOWY_BEACH, MapColor.SNOW),
            Map.entry(Biomes.GROVE, MapColor.SNOW),
            Map.entry(Biomes.SNOWY_SLOPES, MapColor.SNOW),
            Map.entry(Biomes.FROZEN_PEAKS, MapColor.SNOW),
            Map.entry(Biomes.JAGGED_PEAKS, MapColor.SNOW),
            Map.entry(Biomes.ICE_SPIKES, MapColor.ICE),
            Map.entry(Biomes.FROZEN_OCEAN, MapColor.ICE),
            Map.entry(Biomes.DEEP_FROZEN_OCEAN, MapColor.ICE),
            Map.entry(Biomes.FROZEN_RIVER, MapColor.ICE),
            Map.entry(Biomes.MUSHROOM_FIELDS, MapColor.COLOR_PURPLE),
            Map.entry(Biomes.NETHER_WASTES, MapColor.NETHER),
            Map.entry(Biomes.CRIMSON_FOREST, MapColor.CRIMSON_NYLIUM),
            Map.entry(Biomes.WARPED_FOREST, MapColor.WARPED_NYLIUM),
            Map.entry(Biomes.SOUL_SAND_VALLEY, MapColor.COLOR_BROWN),
            Map.entry(Biomes.BASALT_DELTAS, MapColor.STONE),
            Map.entry(Biomes.THE_END, MapColor.SAND),
            Map.entry(Biomes.END_HIGHLANDS, MapColor.SAND),
            Map.entry(Biomes.END_MIDLANDS, MapColor.SAND),
            Map.entry(Biomes.SMALL_END_ISLANDS, MapColor.SAND),
            Map.entry(Biomes.END_BARRENS, MapColor.SAND),
            Map.entry(Biomes.THE_VOID, MapColor.COLOR_BLACK)
    );

    public int color(Holder<Biome> holder, double x, double z) {
        Integer overworldColor = holder.unwrapKey().map(OVERWORLD_COLORS::get).orElse(null);
        if (overworldColor != null) return overworldColor;
        MapColor surface = holder.unwrapKey().map(SURFACES::get).orElse(null);
        if (surface != null) return surface.col;
        Biome biome = holder.value();
        if (holder.is(BiomeTags.IS_OCEAN) || holder.is(BiomeTags.IS_RIVER)) return biome.getWaterColor();
        return grassColor(biome, x, z);
    }

    public int grassColor(Biome biome, double x, double z) {
        double temperature = Mth.clamp(biome.climateSettings.temperature(), 0.0f, 1.0f);
        double downfall = Mth.clamp(biome.climateSettings.downfall(), 0.0f, 1.0f);
        int base = biome.getSpecialEffects().grassColorOverride().orElseGet(() ->
                ColorMapColorUtil.get(temperature, downfall, grassColors, MapColor.GRASS.col));
        return biome.getSpecialEffects().grassColorModifier().modifyColor(x, z, base);
    }
}
