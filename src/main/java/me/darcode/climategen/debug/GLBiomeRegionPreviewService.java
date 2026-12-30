package me.darcode.climategen.debug;

import me.darcode.climategen.ClimateGenPlugin;
import me.darcode.climategen.nms.GLBiomeRegionField;
import me.darcode.climategen.world.GLWorldGenSettings;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class GLBiomeRegionPreviewService {

    private static final int IMAGE_SIZE = 1024;
    private static final int MACRO_BORDER_RGB = new Color(18, 18, 18).getRGB();
    private static final int SUB_BORDER_RGB = new Color(238, 238, 238).getRGB();
    private static final int CENTER_RGB = new Color(220, 48, 48).getRGB();

    private final ClimateGenPlugin plugin;
    private final GLBiomeRegionField regionField = new GLBiomeRegionField();

    public GLBiomeRegionPreviewService(ClimateGenPlugin plugin) {
        this.plugin = plugin;
    }

    public Path create(String worldName, long seed) throws IOException {
        long[][] macroSeeds = new long[IMAGE_SIZE][IMAGE_SIZE];
        long[][] subSeeds = new long[IMAGE_SIZE][IMAGE_SIZE];

        double blocksPerPixel = GLWorldGenSettings.WORLD_SIZE / IMAGE_SIZE;

        for (int pixelZ = 0; pixelZ < IMAGE_SIZE; pixelZ++) {
            int blockZ = (int) Math.floor(
                    -GLWorldGenSettings.WORLD_RADIUS
                            + (pixelZ + 0.5) * blocksPerPixel
            );

            for (int pixelX = 0; pixelX < IMAGE_SIZE; pixelX++) {
                int blockX = (int) Math.floor(
                        -GLWorldGenSettings.WORLD_RADIUS
                                + (pixelX + 0.5) * blocksPerPixel
                );

                GLBiomeRegionField.Hierarchy hierarchy = regionField.sample(
                        seed,
                        blockX,
                        blockZ
                );

                macroSeeds[pixelZ][pixelX] = hierarchy.macroSeed();
                subSeeds[pixelZ][pixelX] = hierarchy.subSeed();
            }
        }

        BufferedImage image = new BufferedImage(
                IMAGE_SIZE,
                IMAGE_SIZE,
                BufferedImage.TYPE_INT_RGB
        );

        for (int z = 0; z < IMAGE_SIZE; z++) {
            for (int x = 0; x < IMAGE_SIZE; x++) {
                image.setRGB(
                        x,
                        z,
                        regionColor(macroSeeds[z][x], subSeeds[z][x])
                );
            }
        }

        drawSubBorders(image, subSeeds);
        drawMacroBorders(image, macroSeeds);
        drawCenter(image);
        drawLegend(image, blocksPerPixel);

        Path directory = plugin.getDataFolder()
                .toPath()
                .resolve("previews");

        Files.createDirectories(directory);

        Path output = directory.resolve(
                worldName + "-regions.png"
        );

        ImageIO.write(image, "png", output.toFile());
        return output;
    }

    private int regionColor(long macroSeed, long subSeed) {
        float hue = (float) unit(macroSeed ^ 0x42C11D6B57A39E21L);
        float saturation = 0.42f + (float) unit(subSeed ^ 0x7A66E3B91C5D204FL) * 0.18f;
        float brightness = 0.68f + (float) unit(subSeed ^ 0xD930A5176B4F82E3L) * 0.22f;
        return Color.HSBtoRGB(hue, saturation, brightness);
    }

    private void drawSubBorders(BufferedImage image, long[][] seeds) {
        for (int z = 1; z < IMAGE_SIZE; z++) {
            for (int x = 1; x < IMAGE_SIZE; x++) {
                long current = seeds[z][x];
                if (current != seeds[z][x - 1]
                        || current != seeds[z - 1][x]) {
                    image.setRGB(x, z, SUB_BORDER_RGB);
                }
            }
        }
    }

    private void drawMacroBorders(BufferedImage image, long[][] seeds) {
        boolean[][] border = new boolean[IMAGE_SIZE][IMAGE_SIZE];

        for (int z = 1; z < IMAGE_SIZE; z++) {
            for (int x = 1; x < IMAGE_SIZE; x++) {
                long current = seeds[z][x];
                border[z][x] = current != seeds[z][x - 1]
                        || current != seeds[z - 1][x];
            }
        }

        for (int z = 0; z < IMAGE_SIZE; z++) {
            for (int x = 0; x < IMAGE_SIZE; x++) {
                if (!border[z][x]) {
                    continue;
                }

                for (int dz = -1; dz <= 1; dz++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int drawX = x + dx;
                        int drawZ = z + dz;

                        if (drawX >= 0 && drawX < IMAGE_SIZE
                                && drawZ >= 0 && drawZ < IMAGE_SIZE) {
                            image.setRGB(drawX, drawZ, MACRO_BORDER_RGB);
                        }
                    }
                }
            }
        }
    }

    private void drawCenter(BufferedImage image) {
        int center = IMAGE_SIZE / 2;

        for (int offset = -5; offset <= 5; offset++) {
            image.setRGB(center + offset, center, CENTER_RGB);
            image.setRGB(center, center + offset, CENTER_RGB);
        }
    }

    private void drawLegend(BufferedImage image, double blocksPerPixel) {
        Graphics2D graphics = image.createGraphics();

        try {
            graphics.setRenderingHint(
                    RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON
            );

            int x = 18;
            int y = 18;
            int width = 335;
            int height = 126;

            graphics.setColor(new Color(0, 0, 0, 180));
            graphics.fillRoundRect(x, y, width, height, 12, 12);

            graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
            graphics.setColor(Color.WHITE);
            graphics.drawString(
                    "Macro regions - ~" + GLBiomeRegionField.MACRO_REGION_SIZE + " blocks",
                    x + 12,
                    y + 24
            );
            graphics.drawString(
                    "Sub regions - target ~150-300 blocks",
                    x + 12,
                    y + 47
            );
            graphics.drawString(
                    String.format("Scale - %.2f blocks per pixel", blocksPerPixel),
                    x + 12,
                    y + 70
            );

            graphics.setColor(new Color(MACRO_BORDER_RGB));
            graphics.fillRect(x + 12, y + 86, 18, 6);
            graphics.setColor(Color.WHITE);
            graphics.drawString("Macro border", x + 40, y + 95);

            graphics.setColor(new Color(SUB_BORDER_RGB));
            graphics.fillRect(x + 166, y + 86, 18, 6);
            graphics.setColor(Color.WHITE);
            graphics.drawString("Sub border", x + 194, y + 95);
        } finally {
            graphics.dispose();
        }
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
}
