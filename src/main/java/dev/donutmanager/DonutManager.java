package dev.donutmanager;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public class DonutManager implements ClientModInitializer {
    private static boolean openRequested;

    @Override
    public void onInitializeClient() {
        State.load();
        KeyMapping key = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.donutmanager.open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J,
                KeyMapping.Category.register(Identifier.fromNamespaceAndPath("donutmanager", "main"))));

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) State.onServerMessage(message.getString());
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) ->
                dispatcher.register(ClientCommands.literal("dm").executes(ctx -> {
                    openRequested = true;
                    return 1;
                })));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.consumeClick()) openRequested = true;
            if (openRequested) {
                openRequested = false;
                client.setScreenAndShow(new Panel());
            }
            State.tick();
        });
    }
}
