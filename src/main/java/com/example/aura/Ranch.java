package com.example.aura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Ranch: jumps between points on a circle around one locked target: move -> check -> attack -> next point. */
public final class Ranch {

	private static final double RADIUS = 2.5;
	private static final int POINTS = 24;
	/** Ticks spent on one point. */
	private static final int STAY = 8;

	private static AbstractClientPlayer target;
	private static int point = 0;
	/** Points not used yet in this round, in random order (so they do not repeat). */
	private static final java.util.List<Integer> bag = new java.util.ArrayList<>();
	private static int ticks = 0;
	/** Where the last jump put us (only for the debug line). */
	private static Vec3 lastJump = null;

	private Ranch() {
	}

	public static AbstractClientPlayer target() {
		return target;
	}

	public static void reset() {
		target = null;
		ticks = 0;
		lastJump = null;
		bag.clear();
	}

	public static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (!p.isAlive()) {
			stop(mc, "вы погибли");
			return;
		}

		if (target == null) {
			target = findNearest(mc);
			if (target == null) {
				stop(mc, "рядом нет игроков");
				return;
			}
			ticks = 0;
		}

		// the target is locked: we never switch to another player
		if (!target.isAlive() || target.isRemoved() || target.level() != mc.level
				|| p.distanceTo(target) > AuraClient.followRange * 2) {
			stop(mc, "цель побеждена или пропала");
			return;
		}

		if (ticks <= 0) {
			// 1) move; if every point is blocked we stay and try again next tick
			// jump only when the weapon will be charged in ~2 ticks, so every jump gets a hit
			if (p.getAttackStrengthScale(2.5f) >= 1.0f && moveToNextPoint(mc)) ticks = STAY;
			return;
		}
		ticks--;
		if (lastJump != null && ticks == STAY - 1) {
			double off = p.position().distanceTo(lastJump);
			if (off > 0.8) debug(p, "позиция откатилась на " + String.format("%.1f", off));
			else debug(p, "точка " + point + " ок");
		}

		// 2) check, one tick or more after the move so the server already knows our position
		lookAt(p, target);
		double reach = Math.min(AuraClient.range, p.entityInteractionRange() - 0.1);
		double dist = Math.sqrt(target.getBoundingBox().distanceToSqr(p.getEyePosition()));
		// two ticks on the point first, so the server surely has the new position
		if (ticks <= STAY - 2 && dist <= reach && p.hasLineOfSight(target) && !p.isUsingItem()
				&& p.getAttackStrengthScale(0.5f) >= 1.0f) {
			// 3) attack
			mc.gameMode.attack(p, target);
			p.swing(InteractionHand.MAIN_HAND);
			VisualFx.hit(mc.level, target);
			ticks = 0; // 4) next point
			debug(p, "удар с точки " + point);
		} else if (ticks == 0) {
			debug(p, "нет удара: дист " + String.format("%.1f", dist)
					+ ", видно " + p.hasLineOfSight(target)
					+ ", заряд " + String.format("%.2f", p.getAttackStrengthScale(0.5f)));
		}
	}

	private static boolean moveToNextPoint(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (bag.isEmpty()) {
			for (int i = 0; i < POINTS; i++) bag.add(i);
			java.util.Collections.shuffle(bag);
		}
		for (int i = 0; i < bag.size(); i++) {
			int next = bag.get(i);
			double angle = Math.PI * 2.0 * next / POINTS;
			Vec3 pos = new Vec3(target.getX() + Math.cos(angle) * RADIUS, target.getY(),
					target.getZ() + Math.sin(angle) * RADIUS);
			if (!isSafe(mc, p, pos)) continue;
			point = next;
			bag.remove(i);
			p.setPos(pos.x, pos.y, pos.z);
			p.setDeltaMovement(Vec3.ZERO);
			lastJump = pos;
			lookAt(p, target);
			return true;
		}
		bag.clear(); // every unused point is blocked: start a new round
		return false;
	}

	/** Free space along the whole way (no jumps through walls) and solid, dry ground under the point. */
	private static boolean isSafe(Minecraft mc, LocalPlayer p, Vec3 pos) {
		Vec3 way = pos.subtract(p.position());
		int steps = Math.max(1, (int) Math.ceil(way.length() / 0.4));
		for (int s = 1; s <= steps; s++) {
			Vec3 part = way.scale((double) s / steps);
			if (!mc.level.noCollision(p, p.getBoundingBox().move(part))) return false;
		}
		AABB below = p.getBoundingBox().move(way).move(0.0, -1.0, 0.0);
		return !mc.level.noCollision(p, below) && !mc.level.containsAnyLiquid(below);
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

	/** Also goes to logs/latest.log, so it can be sent for checking. */
	private static void debug(LocalPlayer p, String text) {
		p.displayClientMessage(Component.literal("Ranch: " + text), true);
		System.out.println("[Ranch] " + text);
	}

	private static void stop(Minecraft mc, String reason) {
		AuraClient.ranch = false;
		reset();
		mc.player.displayClientMessage(Component.literal("Ranch выключен: " + reason), true);
	}
}
