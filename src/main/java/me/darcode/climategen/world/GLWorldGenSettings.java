package me.darcode.climategen.world;

public final class GLWorldGenSettings {

    public static final double WORLD_SIZE = 4096.0;
    public static final double HORIZONTAL_SCALE = WORLD_SIZE / 8192.0;
    public static final double WORLD_RADIUS = WORLD_SIZE / 2.0;
    public static final double OCEAN_MARGIN = 256.0 * HORIZONTAL_SCALE;
    public static final double ISLAND_MAX_DIAMETER = WORLD_SIZE - OCEAN_MARGIN * 2.0;
    public static final double ISLAND_MAX_RADIUS = ISLAND_MAX_DIAMETER / 2.0;
    public static final double CENTER_X = 0.0;
    public static final double CENTER_Z = 0.0;

    private GLWorldGenSettings() {
    }
}
