package dev.anvilorder.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where a container screen sits, so the overlay can line up with its slots. */
@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenAccessor {
	@Accessor("leftPos")
	int anvilorder$leftPos();

	@Accessor("topPos")
	int anvilorder$topPos();

	@Accessor("imageWidth")
	int anvilorder$imageWidth();

	@Accessor("imageHeight")
	int anvilorder$imageHeight();
}
