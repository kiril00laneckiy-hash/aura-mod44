package com.example.aura;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;

/** While the left mouse button is held, keeps hitting the entity under the crosshair. */
public final class Clicker {

	public static boolean enabled = false;
	public static int cps = 10;
	private static float progress = 0;

	private Clicker() {
	}

	public static void nextSpeed() {
		cps = cps >= 14 ? 4 : cps + 2;
	}

	public static void tick(Minecraft mc) {
		if (!enabled || mc.player == null || mc.gameMode == null || mc.screen != null
				|| mc.player.isUsingItem() || !mc.options.keyAttack.isDown()
				|| !(mc.hitResult instanceof EntityHitResult hit)) {
			progress = 0;
			return;
		}
		progress += cps / 20.0f;
		if (progress >= 1.0f) {
			progress -= 1.0f;
			mc.gameMode.attack(mc.player, hit.getEntity());
			mc.player.swing(InteractionHand.MAIN_HAND);
		}
	}
}
