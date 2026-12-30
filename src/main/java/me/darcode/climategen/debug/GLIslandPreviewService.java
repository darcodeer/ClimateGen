package me.darcode.climategen.debug;

import me.darcode.climategen.ClimateGenPlugin;
import me.darcode.climategen.island.GLContinentalnessPolicy;
import me.darcode.climategen.island.GLContinentalnessZone;
import me.darcode.climategen.island.GLIslandField;
import me.darcode.climategen.island.GLIslandSample;
import me.darcode.climategen.world.GLWorldGenSettings;
import org.bukkit.World;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class GLIslandPreviewService {

    private static final int IMAGE_SIZE = 1024;

    private static final int GUARANTEED_LAND_COLOR =
            new Color(78, 132, 72).getRGB();
    private static final int LAND_TRANSITION_COLOR =
            new Color(151, 165, 95).getRGB();
    private static final int VANILLA_COAST_COLOR =
            new Color(222, 204, 154).getRGB();
    private static final int FORCED_OCEAN_COLOR =
            new Color(28, 67, 102).getRGB();
    private static final int OUTSIDE_WORLD_COLOR =
            new Color(17, 42, 67).getRGB();
    private static final int CENTER_COLOR =
            new Color(210, 55, 55).getRGB();

    private final ClimateGenPlugin plugin;
    private final GLIslandField islandField;

    public GLIslandPreviewService(
            ClimateGenPlugin plugin,
            GLIslandField islandField
    ) {
        this.plugin = plugin;
        this.islandField = islandField;
    }

    public Path create(World world) throws IOException {
        BufferedImage image = new BufferedImage(
                IMAGE_SIZE,
                IMAGE_SIZE,
                BufferedImage.TYPE_INT_RGB
        );

        double blocksPerPixel =
                GLWorldGenSettings.WORLD_SIZE / IMAGE_SIZE;

        for (int pixelZ = 0; pixelZ < IMAGE_SIZE; pixelZ++) {
            double z = -GLWorldGenSettings.WORLD_RADIUS
                    + (pixelZ + 0.5) * blocksPerPixel;

            for (int pixelX = 0; pixelX < IMAGE_SIZE; pixelX++) {
                double x = -GLWorldGenSettings.WORLD_RADIUS
                        + (pixelX + 0.5) * blocksPerPixel;

                GLIslandSample sample = islandField.sample(
                        world.getSeed(),
                        x,
                        z
                );

                GLContinentalnessZone zone =
                        GLContinentalnessPolicy.previewZone(sample);

                image.setRGB(
                        pixelX,
                        pixelZ,
                        colorFor(zone)
                );
            }
        }

        drawCenter(image);
        drawLegend(image);

        Path directory = plugin.getDataFolder()
                .toPath()
                .resolve("previews");

        Files.createDirectories(directory);

        Path output = directory.resolve(
                world.getName() + "-island.png"
        );

        ImageIO.write(image, "png", output.toFile());
        return output;
    }

    private int colorFor(GLContinentalnessZone zone) {
        return switch (zone) {
            case GUARANTEED_LAND -> GUARANTEED_LAND_COLOR;
            case LAND_TRANSITION -> LAND_TRANSITION_COLOR;
            case VANILLA_COAST -> VANILLA_COAST_COLOR;
            case FORCED_OCEAN -> FORCED_OCEAN_COLOR;
            case OUTSIDE_WORLD -> OUTSIDE_WORLD_COLOR;
        };
    }

    private void drawCenter(BufferedImage image) {
        int center = IMAGE_SIZE / 2;

        for (int offset = -4; offset <= 4; offset++) {
            image.setRGB(center + offset, center, CENTER_COLOR);
            image.setRGB(center, center + offset, CENTER_COLOR);
        }
    }

    private void drawLegend(BufferedImage image) {
        Graphics2D graphics = image.createGraphics();

        try {
            graphics.setRenderingHint(
                    RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON
            );

            int x = 18;
            int y = 18;
            int width = 250;
            int rowHeight = 24;
            int padding = 10;

            graphics.setColor(new Color(0, 0, 0, 165));
            graphics.fillRoundRect(
                    x,
                    y,
                    width,
                    rowHeight * 4 + padding * 2,
                    12,
                    12
            );

            graphics.setFont(new Font(
                    Font.SANS_SERIF,
                    Font.PLAIN,
                    15
            ));

            drawLegendRow(
                    graphics,
                    x + padding,
                    y + padding,
                    GUARANTEED_LAND_COLOR,
                    "Guaranteed land"
            );
            drawLegendRow(
                    graphics,
                    x + padding,
                    y + padding + rowHeight,
                    LAND_TRANSITION_COLOR,
                    "Land transition"
            );
            drawLegendRow(
                    graphics,
                    x + padding,
                    y + padding + rowHeight * 2,
                    VANILLA_COAST_COLOR,
                    "Vanilla coast"
            );
            drawLegendRow(
                    graphics,
                    x + padding,
                    y + padding + rowHeight * 3,
                    FORCED_OCEAN_COLOR,
                    "Forced ocean"
            );
        } finally {
            graphics.dispose();
        }
    }

    private void drawLegendRow(
            Graphics2D graphics,
            int x,
            int y,
            int rgb,
            String label
    ) {
        graphics.setColor(new Color(rgb));
        graphics.fillRect(x, y + 3, 16, 16);

        graphics.setColor(Color.WHITE);
        graphics.drawString(label, x + 26, y + 17);
    }
}
