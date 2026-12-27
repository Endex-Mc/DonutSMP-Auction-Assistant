package dev.endex.auction;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public class AssistantMod implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("donutauction", "main"));
        KeyMapping open = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.donutauction.open",
                InputConstants.Type.KEYBOARD, InputConstants.KEY_I, category));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (open.consumeClick()) {
                if (client.player != null && !client.player.getMainHandItem().isEmpty()) {
                    client.gui.setScreen(new SellScreen(client.player.getMainHandItem().copy()));
                }
            }
        });
    }
}
