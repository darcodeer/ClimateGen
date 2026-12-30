package me.darcode.climategen.island;

import me.darcode.climategen.world.GLWorldGenSettings;

import java.util.Arrays;

final class GLIslandMask {

    static final int GRID_STEP = 4;
    private static final int GRID_SIZE = (int) (GLWorldGenSettings.WORLD_SIZE / GRID_STEP) + 1;
    private static final int CELL_COUNT = GRID_SIZE * GRID_SIZE;
    private static final float INFINITY = Float.MAX_VALUE / 8.0F;
    private static final float DIAGONAL_COST = 1.41421356F;

    private final byte[] land;
    private final float[] signedDistance;

    GLIslandMask(byte[] land) {
        if (land.length != CELL_COUNT) {
            throw new IllegalArgumentException("Unexpected island mask size");
        }

        this.land = land;
        this.signedDistance = buildSignedDistance(land);
    }

    static int gridSize() {
        return GRID_SIZE;
    }

    static int cellCount() {
        return CELL_COUNT;
    }

    static int index(int gridX, int gridZ) {
        return gridZ * GRID_SIZE + gridX;
    }

    static double worldX(int gridX) {
        return -GLWorldGenSettings.WORLD_RADIUS + gridX * GRID_STEP;
    }

    static double worldZ(int gridZ) {
        return -GLWorldGenSettings.WORLD_RADIUS + gridZ * GRID_STEP;
    }

    static int centerGrid() {
        return GRID_SIZE / 2;
    }

    static boolean insideGrid(int gridX, int gridZ) {
        return gridX >= 0 && gridZ >= 0 && gridX < GRID_SIZE && gridZ < GRID_SIZE;
    }

    boolean isLand(int gridX, int gridZ) {
        return land[index(gridX, gridZ)] != 0;
    }

    double signedDistance(double x, double z) {
        double gridX = (x + GLWorldGenSettings.WORLD_RADIUS) / GRID_STEP;
        double gridZ = (z + GLWorldGenSettings.WORLD_RADIUS) / GRID_STEP;

        int x0 = clamp((int) Math.floor(gridX), 0, GRID_SIZE - 1);
        int z0 = clamp((int) Math.floor(gridZ), 0, GRID_SIZE - 1);
        int x1 = Math.min(x0 + 1, GRID_SIZE - 1);
        int z1 = Math.min(z0 + 1, GRID_SIZE - 1);

        double tx = clamp(gridX - x0, 0.0, 1.0);
        double tz = clamp(gridZ - z0, 0.0, 1.0);

        double top = lerp(distanceAt(x0, z0), distanceAt(x1, z0), tx);
        double bottom = lerp(distanceAt(x0, z1), distanceAt(x1, z1), tx);
        return lerp(top, bottom, tz);
    }

    private float[] buildSignedDistance(byte[] mask) {
        float[] distance = new float[CELL_COUNT];
        Arrays.fill(distance, INFINITY);

        for (int z = 0; z < GRID_SIZE; z++) {
            for (int x = 0; x < GRID_SIZE; x++) {
                int current = index(x, z);
                boolean currentLand = mask[current] != 0;

                if ((x > 0 && (mask[index(x - 1, z)] != 0) != currentLand)
                        || (x + 1 < GRID_SIZE && (mask[index(x + 1, z)] != 0) != currentLand)
                        || (z > 0 && (mask[index(x, z - 1)] != 0) != currentLand)
                        || (z + 1 < GRID_SIZE && (mask[index(x, z + 1)] != 0) != currentLand)) {
                    distance[current] = 0.0F;
                }
            }
        }

        for (int z = 0; z < GRID_SIZE; z++) {
            for (int x = 0; x < GRID_SIZE; x++) {
                int current = index(x, z);
                float value = distance[current];

                if (x > 0) {
                    value = Math.min(value, distance[index(x - 1, z)] + 1.0F);
                }
                if (z > 0) {
                    value = Math.min(value, distance[index(x, z - 1)] + 1.0F);
                    if (x > 0) {
                        value = Math.min(value, distance[index(x - 1, z - 1)] + DIAGONAL_COST);
                    }
                    if (x + 1 < GRID_SIZE) {
                        value = Math.min(value, distance[index(x + 1, z - 1)] + DIAGONAL_COST);
                    }
                }

                distance[current] = value;
            }
        }

        for (int z = GRID_SIZE - 1; z >= 0; z--) {
            for (int x = GRID_SIZE - 1; x >= 0; x--) {
                int current = index(x, z);
                float value = distance[current];

                if (x + 1 < GRID_SIZE) {
                    value = Math.min(value, distance[index(x + 1, z)] + 1.0F);
                }
                if (z + 1 < GRID_SIZE) {
                    value = Math.min(value, distance[index(x, z + 1)] + 1.0F);
                    if (x > 0) {
                        value = Math.min(value, distance[index(x - 1, z + 1)] + DIAGONAL_COST);
                    }
                    if (x + 1 < GRID_SIZE) {
                        value = Math.min(value, distance[index(x + 1, z + 1)] + DIAGONAL_COST);
                    }
                }

                distance[current] = value;
            }
        }

        for (int index = 0; index < distance.length; index++) {
            float blocks = distance[index] * GRID_STEP;
            distance[index] = mask[index] != 0 ? blocks : -blocks;
        }

        return distance;
    }

    private double distanceAt(int gridX, int gridZ) {
        return signedDistance[index(gridX, gridZ)];
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double lerp(double from, double to, double factor) {
        return from + (to - from) * factor;
    }
}
