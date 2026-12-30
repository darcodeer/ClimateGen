package me.darcode.climategen.worldgen;

import io.papermc.paper.registry.keys.StructureKeys;
import me.darcode.climategen.island.GLClimateField;
import me.darcode.climategen.island.GLTemperatureBand;
import org.bukkit.Registry;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.AsyncStructureSpawnEvent;
import org.bukkit.generator.structure.Structure;
import org.bukkit.util.BoundingBox;

import java.util.Set;

public final class GLStructureGenerationListener implements Listener {

    private static final int TRIAL_CLIMATE_SAMPLE_STEP = 8;
    private static final long MONUMENT_CHANCE_DENOMINATOR = 10L;

    private final Set<Structure> disabledStructures = Set.of(
            Registry.STRUCTURE.getOrThrow(StructureKeys.BURIED_TREASURE),
            Registry.STRUCTURE.getOrThrow(StructureKeys.IGLOO),
            Registry.STRUCTURE.getOrThrow(StructureKeys.VILLAGE_DESERT),
            Registry.STRUCTURE.getOrThrow(StructureKeys.VILLAGE_PLAINS),
            Registry.STRUCTURE.getOrThrow(StructureKeys.VILLAGE_SAVANNA),
            Registry.STRUCTURE.getOrThrow(StructureKeys.VILLAGE_SNOWY),
            Registry.STRUCTURE.getOrThrow(StructureKeys.VILLAGE_TAIGA)
    );

    private final Structure trialChambers = Registry.STRUCTURE.getOrThrow(
            StructureKeys.TRIAL_CHAMBERS
    );

    private final Structure monument = Registry.STRUCTURE.getOrThrow(
            StructureKeys.MONUMENT
    );

    private final GLClimateField climateField = new GLClimateField();

    @EventHandler
    public void onStructureSpawn(AsyncStructureSpawnEvent event) {
        if (!event.getWorld().key().namespace().equals("climategen")) {
            return;
        }

        Structure structure = event.getStructure();

        if (disabledStructures.contains(structure)) {
            event.setCancelled(true);
            return;
        }

        if (structure.equals(monument)) {
            if (!allowsMonument(event)) {
                event.setCancelled(true);
            }
            return;
        }

        if (structure.equals(trialChambers)
                && !isTrialChamberClimateAllowed(event)) {
            event.setCancelled(true);
        }
    }

    private boolean allowsMonument(AsyncStructureSpawnEvent event) {
        BoundingBox box = event.getBoundingBox();
        long hash = event.getWorld().getSeed();
        hash ^= Double.doubleToLongBits(box.getCenterX()) * 0x9E3779B97F4A7C15L;
        hash ^= Double.doubleToLongBits(box.getCenterZ()) * 0xC2B2AE3D27D4EB4FL;
        hash = mix64(hash);

        return Long.remainderUnsigned(hash, MONUMENT_CHANCE_DENOMINATOR) == 0L;
    }

    private long mix64(long value) {
        value ^= value >>> 30;
        value *= 0xBF58476D1CE4E5B9L;
        value ^= value >>> 27;
        value *= 0x94D049BB133111EBL;
        return value ^ value >>> 31;
    }

    private boolean isTrialChamberClimateAllowed(
            AsyncStructureSpawnEvent event
    ) {
        BoundingBox box = event.getBoundingBox();
        long seed = event.getWorld().getSeed();

        int minX = (int) Math.floor(box.getMinX());
        int maxX = (int) Math.ceil(box.getMaxX());
        int minZ = (int) Math.floor(box.getMinZ());
        int maxZ = (int) Math.ceil(box.getMaxZ());

        for (int z = minZ; z <= maxZ; z += TRIAL_CLIMATE_SAMPLE_STEP) {
            for (int x = minX; x <= maxX; x += TRIAL_CLIMATE_SAMPLE_STEP) {
                if (!allowsTrialChambers(seed, x, z)) {
                    return false;
                }
            }

            if (!allowsTrialChambers(seed, maxX, z)) {
                return false;
            }
        }

        for (int x = minX; x <= maxX; x += TRIAL_CLIMATE_SAMPLE_STEP) {
            if (!allowsTrialChambers(seed, x, maxZ)) {
                return false;
            }
        }

        return allowsTrialChambers(seed, maxX, maxZ);
    }

    private boolean allowsTrialChambers(long seed, int x, int z) {
        double temperature = climateField.temperature(seed, x, z);

        return GLTemperatureBand
                .fromVanillaTemperature(temperature)
                .allowsTrialChambers();
    }
}
