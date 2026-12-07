package com.github.aruma256.pocketpalette.fabric.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.github.aruma256.pocketpalette.client.PocketPaletteClient;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.client.MouseHandler;
import net.minecraft.world.entity.player.Inventory;

@Mixin(MouseHandler.class)
public abstract class MouseScrollRedirector {

	@WrapOperation(method = "onScroll", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;swapPaint(D)V"))
	private void pocketpalette_redirectedSwapPaint(Inventory inventory, double scrollAmount, Operation<Void> original) {
		if (PocketPaletteClient.onScroll((int)Math.signum(scrollAmount))) {
			return;
		}
		original.call(inventory, scrollAmount);
	}

}
