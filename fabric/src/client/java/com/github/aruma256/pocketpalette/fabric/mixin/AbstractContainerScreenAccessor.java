package com.github.aruma256.pocketpalette.fabric.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {

	@Invoker("getHoveredSlot")
	// Returns null when no slot is under the mouse.
	SlotWidget pocketpalette$getHoveredSlotWidget();
}
