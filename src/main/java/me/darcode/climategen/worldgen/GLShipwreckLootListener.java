package me.darcode.climategen.worldgen;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.LootGenerateEvent;
import org.bukkit.loot.LootTables;

import java.util.Set;

public final class GLShipwreckLootListener implements Listener {

    private static final Set<NamespacedKey> SHIPWRECK_LOOT_TABLES = Set.of(
            LootTables.SHIPWRECK_MAP.getKey(),
            LootTables.SHIPWRECK_SUPPLY.getKey(),
            LootTables.SHIPWRECK_TREASURE.getKey()
    );

    @EventHandler(ignoreCancelled = true)
    public void onLootGenerate(LootGenerateEvent event) {
        if (!event.getWorld().key().namespace().equals("climategen")
                || !SHIPWRECK_LOOT_TABLES.contains(event.getLootTable().getKey())) {
            return;
        }

        event.getLoot().removeIf(item -> item.getType() == Material.DIAMOND);
    }
}
