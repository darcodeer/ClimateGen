package me.darcode.climategen;

import me.darcode.climategen.command.ClimateGenCommandRegistrar;
import me.darcode.climategen.debug.GLBiomeRegionPreviewService;
import me.darcode.climategen.debug.GLBiomeRenderService;
import me.darcode.climategen.debug.GLIslandPreviewService;
import me.darcode.climategen.island.GLIslandField;
import me.darcode.climategen.nms.GLNmsWorldFactory;
import me.darcode.climategen.world.GLWorldService;
import me.darcode.climategen.world.GLWorldBatchService;
import me.darcode.climategen.worldgen.GLStructureGenerationListener;
import me.darcode.climategen.worldgen.GLShipwreckLootListener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.logging.Level;

public final class ClimateGenPlugin extends JavaPlugin {

    public static final String BUILD = "6.47";
    private GLWorldBatchService batchService;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        getServer().getPluginManager().registerEvents(
                new GLStructureGenerationListener(),
                this
        );

        getServer().getPluginManager().registerEvents(
                new GLShipwreckLootListener(),
                this
        );

        // Регистрируем команду напрямую через современный Paper BasicCommand API
        // до инициализации NMS, чтобы /climategen оставалась доступной даже
        // при ошибке worldgen-кода
        ClimateGenCommandRegistrar command = new ClimateGenCommandRegistrar();
        registerCommand("climategen", command);

        getLogger().info("ClimateGen build " + BUILD + " enabled");
        getLogger().info("ClimateGen command registered directly");

        try {
            GLIslandField islandField = new GLIslandField();
            GLNmsWorldFactory worldFactory = new GLNmsWorldFactory(islandField);
            GLWorldService worldService = new GLWorldService(this, worldFactory);
            GLIslandPreviewService previewService = new GLIslandPreviewService(this, islandField);
            GLBiomeRegionPreviewService regionPreviewService = new GLBiomeRegionPreviewService(this);
            GLBiomeRenderService renderService = new GLBiomeRenderService(this);

            batchService = new GLWorldBatchService(this, worldService, renderService);
            command.attach(worldService, islandField, previewService, regionPreviewService, renderService, batchService);

            getLogger().info("ClimateGen runtime initialized");
            getLogger().info("Automatic loading of old test worlds is disabled");
        } catch (RuntimeException | LinkageError exception) {
            command.failInitialization(exception);

            getLogger().log(
                    Level.SEVERE,
                    "ClimateGen runtime initialization failed, diagnostic command remains available",
                    exception
            );
        }
    }

    @Override
    public void onDisable() {
        if (batchService != null) batchService.close();
    }
}
