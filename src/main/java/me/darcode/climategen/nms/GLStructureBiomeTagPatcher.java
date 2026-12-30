package me.darcode.climategen.nms;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.level.biome.Biome;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class GLStructureBiomeTagPatcher {

    private GLStructureBiomeTagPatcher() {
    }

    static synchronized void allowOceanMonumentsInAllOceans(RegistryAccess registryAccess) {
        Registry<Biome> biomeRegistry = registryAccess.lookupOrThrow(Registries.BIOME);
        List<Holder<Biome>> oceanBiomes = holdersOf(biomeRegistry, BiomeTags.IS_OCEAN);
        if (oceanBiomes.isEmpty()) {
            throw new IllegalStateException("Biome tag #minecraft:is_ocean пуст");
        }

        if (holdersOf(biomeRegistry, BiomeTags.HAS_OCEAN_MONUMENT).equals(oceanBiomes)) {
            return;
        }

        Map<TagKey<Biome>, List<Holder<Biome>>> tags = new LinkedHashMap<>();
        biomeRegistry.getTags().forEach(named -> tags.put(named.key(), named.stream().toList()));
        tags.put(BiomeTags.HAS_OCEAN_MONUMENT, oceanBiomes);

        Registry.PendingTags<Biome> pendingTags = biomeRegistry.prepareTagReload(
                new TagLoader.LoadResult<>(Registries.BIOME, tags)
        );
        pendingTags.apply();

        List<Holder<Biome>> monumentBiomes = holdersOf(
                biomeRegistry,
                BiomeTags.HAS_OCEAN_MONUMENT
        );
        if (!monumentBiomes.equals(oceanBiomes)) {
            throw new IllegalStateException(
                    "Не удалось заменить #minecraft:has_structure/ocean_monument на #minecraft:is_ocean"
            );
        }
    }

    private static List<Holder<Biome>> holdersOf(
            Registry<Biome> biomeRegistry,
            TagKey<Biome> tag
    ) {
        return biomeRegistry.get(tag)
                .map(HolderSet.Named::stream)
                .orElseGet(java.util.stream.Stream::empty)
                .toList();
    }
}
