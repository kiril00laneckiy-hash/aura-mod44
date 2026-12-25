package com.example.aura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** While the bind is held: wind charge under the feet -> mace -> smash on the way down -> repeat. */
public final class AutoMace {

	private static AbstractClientPlayer target;
	private static int prevSlot = -1; // -1 = not active
	private static boolean launched = false;
	private static boolean done = false; // target died: wait until the key is released
	private static int airTicks = 0;
	private static int hitCd = 0;

	private AutoMace() {
	}

	/** Returns true while Auto Mace controls the player. */
	public static boolean tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (mc.screen != null || !p.isAlive() || !Tools.down(Tools.maceKey)) {
			stop(p);
			done = false;
			return false;
		}
		if (done) return false;

		int mace = slot(p, Items.MACE);
		if (mace < 0) {
			msg(p, "Нет булавы в хотбаре");
			stop(p);
			return false;
		}

		if (target == null) {
			target = findNearest(mc);
			if (target == null) {
				msg(p, "Рядом нет игроков");
				return false;
			}
		}
		if (!target.isAlive() || target.isRemoved() || target.level() != mc.level
				|| p.distanceTo(target) > AuraClient.followRange * 3) {
			stop(p);
			done = true;
			return false;
		}

		if (prevSlot < 0) prevSlot = p.getInventory().getSelectedSlot();
		if (p.isUsingItem()) mc.gameMode.releaseUsingItem(p);
		if (hitCd > 0) hitCd--;

		if (launched) {
			airTicks++;
			// landed (missed, or no Wind Burst): throw the next charge
			if (p.onGround() && airTicks > 6) launched = false;
		}

		if (!launched && p.onGround()) {
			int wind = slot(p, Items.WIND_CHARGE);
			if (wind >= 0) {
				if (!p.getCooldowns().isOnCooldown(p.getInventory().getItem(wind))) {
					p.getInventory().setSelectedSlot(wind);
					p.setXRot(90.0f);
					p.jumpFromGround();
					mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
					p.swing(InteractionHand.MAIN_HAND);
					launched = true;
					airTicks = 0;
				}
				return true;
			}
		}

		// mace only while flying; on the ground and right after a hit - the previous item
		p.getInventory().setSelectedSlot(!p.onGround() && hitCd == 0 ? mace : prevSlot);
		lookAt(p, target);

		boolean falling = !p.onGround() && p.getDeltaMovement().y < 0.0 && p.fallDistance > 1.5;
		double reach = Math.min(AuraClient.range, p.entityInteractionRange() - 0.1);
		double dist = Math.sqrt(target.getBoundingBox().distanceToSqr(p.getEyePosition()));
		if (falling && hitCd == 0 && dist <= reach && p.hasLineOfSight(target)) {
			mc.gameMode.attack(p, target);
			p.swing(InteractionHand.MAIN_HAND);
			VisualFx.hit(mc.level, target);
			hitCd = 8;
			airTicks = 0; // Wind Burst throws us up again
		}
		return true;
	}

	private static void stop(LocalPlayer p) {
		if (prevSlot >= 0) p.getInventory().setSelectedSlot(prevSlot);
		prevSlot = -1;
		target = null;
		launched = false;
		airTicks = 0;
		hitCd = 0;
	}

	private static int slot(LocalPlayer p, Item item) {
		for (int i = 0; i < 9; i++) {
			if (p.getInventory().getItem(i).is(item)) return i;
		}
		return -1;
	}

	private static void msg(LocalPlayer p, String s) {
		p.displayClientMessage(Component.literal(s), true);
	}

	private static void lookAt(LocalPlayer p, AbstractClientPlayer t) {
		Vec3 d = t.getBoundingBox().getCenter().subtract(p.getEyePosition());
		double flat = Math.sqrt(d.x * d.x + d.z * d.z);
		p.setYRot((float) (Mth.atan2(d.z, d.x) * 180.0 / Math.PI) - 90.0f);
		p.setXRot((float) -(Mth.atan2(d.y, flat) * 180.0 / Math.PI));
	}

	private static AbstractClientPlayer findNearest(Minecraft mc) {
		AbstractClientPlayer best = null;
		double bestDist = AuraClient.followRange;
		for (AbstractClientPlayer o : mc.level.players()) {
			if (o == mc.player || !o.isAlive() || o.isSpectator()) continue;
			double d = mc.player.distanceTo(o);
			if (d <= bestDist) {
				bestDist = d;
				best = o;
			}
		}
		return best;
	}
}
