package dev.anvilorder;

import com.mojang.blaze3d.platform.InputConstants;
import dev.anvilorder.auto.Automation;
import dev.anvilorder.gui.AnvilOverlay;
import dev.anvilorder.gui.PlannerScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class AnvilOrderClient implements ClientModInitializer {
	public static final String MOD_ID = "anvil-order";
	public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static final KeyMapping OPEN = new KeyMapping("key.anvil-order.open", InputConstants.KEY_O, CATEGORY);

	@Override
	public void onInitializeClient() {
		KeyMappingHelper.registerKeyMapping(OPEN);
		dev.anvilorder.plan.PlanState.objective = dev.anvilorder.config.AnvilOrderConfig.get().defaultObjective;
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			Automation.tick(client);
			while (OPEN.consumeClick()) {
				if (Automation.running()) {
					Automation.stop(Component.translatable("anvilorder.auto.stopped"));
				} else if (client.player != null && client.level != null && client.gui.screen() == null) {
					client.gui.setScreen(new PlannerScreen());
				}
			}
		});
		AnvilOverlay.register();
	}
}
