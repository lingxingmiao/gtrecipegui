package com.fengmang.gtrecipegui;

import com.cleanroommc.modularui.factory.SimpleGuiFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.input.Keyboard;

@Mod(modid = Tags.MOD_ID, name = Tags.MOD_NAME, version = Tags.VERSION,
        dependencies = "required-after:gregtech;required-after:modularui;")
public class GTRecipeGUI {

    public static final Logger LOGGER = LogManager.getLogger(Tags.MOD_NAME);

    @SideOnly(Side.CLIENT)
    private static KeyBinding openGuiKey;

    @SideOnly(Side.CLIENT)
    private static SimpleGuiFactory factory;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        LOGGER.info("{} initializing...", Tags.MOD_NAME);
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        if (event.getSide() == Side.CLIENT) {
            registerClient();
        }
    }

    @SideOnly(Side.CLIENT)
    private static void registerClient() {
        // ModularUI factory for the pure-client recipe editor (handles JEI/HEI overlay + ghost drag natively)
        factory = new SimpleGuiFactory(Tags.MOD_ID + ".recipe_editor",
                () -> new RecipeEditorGuiHolder());

        openGuiKey = new KeyBinding("key.gtrecipegui.open", Keyboard.KEY_Y, "GT Recipe GUI");
        ClientRegistry.registerKeyBinding(openGuiKey);
        MinecraftForge.EVENT_BUS.register(GTRecipeGUI.class);
        LOGGER.info("Registered key binding (Y) + ModularUI factory.");

        try {
            ClientCommandHandler.instance.registerCommand(new CommandOpenGUI());
            LOGGER.info("Registered /gtrc command on client.");
        } catch (Throwable t) {
            LOGGER.warn("Failed to register /gtrc command: {}", t.toString());
        }
    }

    @SideOnly(Side.CLIENT)
    public static void openGui() {
        Minecraft.getMinecraft().addScheduledTask(() -> {
            try {
                if (factory != null) {
                    factory.openClient();
                    LOGGER.info("Opened GT recipe GUI (ModularUI).");
                } else {
                    LOGGER.error("GUI factory not initialized!");
                }
            } catch (Throwable t) {
                LOGGER.error("Failed to open GT recipe GUI", t);
            }
        });
    }

    @SideOnly(Side.CLIENT)
    @SubscribeEvent
    public static void onKeyInput(InputEvent.KeyInputEvent event) {
        if (openGuiKey != null && openGuiKey.isPressed()) {
            openGui();
        }
    }
}
