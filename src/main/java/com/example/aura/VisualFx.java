package com.example.aura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;

/**
 * Client-side particle visuals: wings (3 selectable styles) and shooting stars.
 * (Sky, moon, stars and fog are done by EnvironmentAttributeProbeMixin.)
 * Nothing here touches the camera, so there is no screen shake.
 */
public final class VisualFx {

	/** Names for the menu. */
	public static final String[] WING_NAMES = {"Дракон", "Демон", "Ангел"};

	/** Overall wing size. */
	private static final double WING_SCALE = 0.52;
	private static final int FEATHER_COUNT = 8;

	// Ender-dragon-like wing (u = outwards, v = up), shoulder at (0, 0).
	// Arm: shoulder -> elbow -> wrist, then a claw. Fingers hang from the arm and the membrane
	// between the finger tips has big concave scallops.
	private static final double[] ELBOW = {1.00, 0.55};
	private static final double[] WRIST = {2.10, 0.95};
	private static final double[] CLAW = {2.55, 1.40};
	/** {base u, base v, tip u, tip v} of every finger. */
	private static final double[][] FINGERS = {
			{0.70, 0.38, 0.65, -1.55},
			{1.20, 0.62, 1.35, -1.65},
			{1.65, 0.80, 2.05, -1.35},
			{2.10, 0.95, 2.80, -0.65}};
	/** Where the membrane ends at the body. */
	private static final double[] BODY = {0.12, -0.95};

	// scratch values for the current tick (the game ticks on one thread)
	private static double sRx, sRz, sFx, sFz, sY, sFlap;
	private static ParticleOptions sBase, sAccent;

	private VisualFx() {
	}

	public static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		ClientLevel level = mc.level;
		if (p == null || level == null || mc.isPaused() || p.isSpectator()) return;
		RandomSource r = p.getRandom();

		// no wings in first person: otherwise their particles fly across the screen when the camera turns
		// wings are drawn in ArmorHud.renderWings
		if (AuraClient.stars) shootingStar(level, p, r);
		if (AuraClient.trail) trail(level, p, r);
		countLanded(level, p);
	}

	/** Purple sparks left behind the feet while moving. */
	private static void trail(ClientLevel level, LocalPlayer p, RandomSource r) {
		double dx = p.getX() - p.xo;
		double dz = p.getZ() - p.zo;
		if (dx * dx + dz * dz < 0.0004) return;
		for (int i = 0; i < 2; i++) {
			level.addParticle(ParticleTypes.WITCH, p.getX() + (r.nextDouble() - 0.5) * 0.5, p.getY() + 0.05 + r.nextDouble() * 0.2,
					p.getZ() + (r.nextDouble() - 0.5) * 0.5, 0.0, 0.02, 0.0);
		}
		if (r.nextInt(3) == 0) {
			level.addParticle(ParticleTypes.END_ROD, p.getX() + (r.nextDouble() - 0.5) * 0.4, p.getY() + 0.1,
					p.getZ() + (r.nextDouble() - 0.5) * 0.4, 0.0, 0.01, 0.0);
		}
	}

	/** Hits in a row: resets when 3 seconds pass without a hit. */
	public static int combo = 0;
	private static int attackId = -1;
	private static long attackTime = -1000;
	private static final java.util.Map<Integer, Integer> prevHurt = new java.util.HashMap<>();

	/** A hit counts only when the enemy really got hurt right after our swing (not blocked, not missed). */
	private static void countLanded(ClientLevel level, LocalPlayer p) {
		long now = level.getGameTime();
		if (combo > 0 && now - comboTime > 60) combo = 0;
		for (net.minecraft.client.player.AbstractClientPlayer o : level.players()) {
			if (o == p) continue;
			int ht = o.hurtTime;
			Integer prev = prevHurt.put(o.getId(), ht);
			if (ht > 0 && (prev == null || prev == 0 || ht > prev) && o.getId() == attackId && now - attackTime <= 8) {
				combo++;
				comboTime = now;
				attackTime = -1000;
			}
		}
	}
	public static long comboTime = 0;

	private static void wings(ClientLevel level, LocalPlayer p, RandomSource r) {
		int style = Math.floorMod(AuraClient.wingStyle, WING_NAMES.length);
		// white glowing particles live long, so they are drawn less often
		if (p.tickCount % (style == 2 ? 3 : 2) != 0) return;

		switch (style) {
			case 1 -> {
				sBase = ParticleTypes.SQUID_INK;
				sAccent = ParticleTypes.SMALL_FLAME;
			}
			case 2 -> {
				sBase = ParticleTypes.END_ROD;
				sAccent = ParticleTypes.ELECTRIC_SPARK;
			}
			default -> {
				sBase = ParticleTypes.SQUID_INK;
				sAccent = ParticleTypes.WITCH;
			}
		}

		double yaw = Math.toRadians(p.yBodyRot);
		sFx = -Math.sin(yaw);
		sFz = Math.cos(yaw);
		sRx = -Math.cos(yaw);
		sRz = -Math.sin(yaw);
		sY = p.getY() + (p.isCrouching() ? 1.15 : 1.40);
		sFlap = Math.sin(p.tickCount * 0.15) * (style == 1 ? 0.30 : 0.22);

		for (int side = -1; side <= 1; side += 2) {
			if (style == 0) {
				enderWing(level, p, side, r, 1.0, false);
			} else if (style == 1) {
				enderWing(level, p, side, r, 1.12, true);
			} else {
				featherWing(level, p, side, 1.2);
			}
		}
	}

	private static double armU(double t) {
		return 1.7 * t;
	}

	private static double armV(double t) {
		return 1.3 * Math.pow(t, 0.85);
	}

	/** Pointed arm and long feathers ending on a diagonal (long at the tip), plus a second short row. */
	private static void featherWing(ClientLevel level, LocalPlayer p, int side, double size) {
		for (int i = 0; i <= 10; i++) {
			double t = i / 10.0;
			point(level, p, side, armU(t) * size, armV(t) * size, false);
		}
		for (int k = 0; k < FEATHER_COUNT; k++) {
			double t = (k + 1) / (double) FEATHER_COUNT;
			double bu = armU(t) * size;
			double bv = armV(t) * size;
			double eu = (0.15 + 1.75 * t) * size;
			double ev = (-0.80 + 0.95 * t + (k % 2 == 0 ? 0.0 : 0.14)) * size;
			featherLine(level, p, side, bu, bv, eu, ev, 7);
			featherLine(level, p, side, bu, bv, bu + (eu - bu) * 0.5, bv + (ev - bv) * 0.5, 3);
		}
	}

	private static void segment(ClientLevel level, LocalPlayer p, int side,
			double u0, double v0, double u1, double v1, int steps, boolean accent) {
		for (int i = 0; i <= steps; i++) {
			double t = i / (double) steps;
			point(level, p, side, u0 + (u1 - u0) * t, v0 + (v1 - v0) * t, accent);
		}
	}

	/**
	 * Ender-dragon style wing. size > 1 and sharp = true give the "demon" version (bigger, spiky tips).
	 */
	private static void enderWing(ClientLevel level, LocalPlayer p, int side, RandomSource r,
			double size, boolean sharp) {
		// arm and claw
		segment(level, p, side, 0, 0, ELBOW[0] * size, ELBOW[1] * size, 5, false);
		segment(level, p, side, ELBOW[0] * size, ELBOW[1] * size, WRIST[0] * size, WRIST[1] * size, 6, false);
		segment(level, p, side, WRIST[0] * size, WRIST[1] * size, CLAW[0] * size, CLAW[1] * size, 3, sharp);

		// fingers (bones)
		for (double[] f : FINGERS) {
			segment(level, p, side, f[0] * size, f[1] * size, f[2] * size, f[3] * size, 8, false);
			if (sharp) {
				// flame at the tip of every finger
				segment(level, p, side, f[0] * size + (f[2] - f[0]) * size * 0.75, f[1] * size + (f[3] - f[1]) * size * 0.75,
						f[2] * size, f[3] * size, 2, true);
			}
		}

		// trailing edge: body -> tip 1 -> tip 2 -> tip 3 -> tip 4, every arc pulled in towards the arm
		double[][] pts = new double[FINGERS.length + 1][];
		pts[0] = BODY;
		for (int i = 0; i < FINGERS.length; i++) {
			pts[i + 1] = new double[] {FINGERS[i][2], FINGERS[i][3]};
		}
		for (int i = 0; i < pts.length - 1; i++) {
			double mu = (pts[i][0] + pts[i + 1][0]) / 2.0;
			double mv = (pts[i][1] + pts[i + 1][1]) / 2.0;
			// pull towards the arm (above): concave scallop
			mv += 0.40;
			segment(level, p, side, pts[i][0] * size, pts[i][1] * size, mu * size, mv * size, 4, true);
			segment(level, p, side, mu * size, mv * size, pts[i + 1][0] * size, pts[i + 1][1] * size, 4, true);
		}
		// inner edge: shoulder to body
		segment(level, p, side, 0, 0, BODY[0] * size, BODY[1] * size, 6, false);

		// a few membrane spots between the fingers
		for (int i = 0; i < 8; i++) {
			int f = r.nextInt(FINGERS.length - 1);
			double r1 = Math.sqrt(r.nextDouble());
			double r2 = r.nextDouble();
			double bu = FINGERS[f][0];
			double bv = FINGERS[f][1];
			double u = bu + r1 * ((1 - r2) * (FINGERS[f][2] - bu) + r2 * (FINGERS[f + 1][2] - bu));
			double v = bv + r1 * ((1 - r2) * (FINGERS[f][3] - bv) + r2 * (FINGERS[f + 1][3] - bv));
			point(level, p, side, u * size, v * size, true);
		}
	}

	private static void featherLine(ClientLevel level, LocalPlayer p, int side,
			double u0, double v0, double u1, double v1, int steps) {
		for (int i = 1; i <= steps; i++) {
			double t = i / (double) steps;
			// last two points of a long feather get the accent colour
			point(level, p, side, u0 + (u1 - u0) * t, v0 + (v1 - v0) * t, i >= steps - 1 && steps >= 5);
		}
	}

	private static void point(ClientLevel level, LocalPlayer p, int side, double u, double v, boolean accent) {
		u *= WING_SCALE;
		v *= WING_SCALE * 0.75;
		// flap = rotation of the wing plane around the shoulder
		double cu = u * Math.cos(sFlap) - v * Math.sin(sFlap);
		double cv = u * Math.sin(sFlap) + v * Math.cos(sFlap);
		double back = 0.42 + 0.10 * cu;
		double x = p.getX() + sRx * side * (0.10 + cu) - sFx * back;
		double z = p.getZ() + sRz * side * (0.10 + cu) - sFz * back;
		double y = sY + cv;
		level.addParticle(accent ? sAccent : sBase, x, y, z, 0.0, 0.0, 0.0);
	}

	/** Hit effect: sparks around the part of the target that we hit. */
	public static void hit(ClientLevel level, net.minecraft.world.entity.Entity t) {
		attackId = t.getId();
		attackTime = level.getGameTime();
		if (!AuraClient.hitFx) return;
		RandomSource r = t.getRandom();
		double cx = t.getX();
		double cy = t.getY() + t.getBbHeight() * 0.6;
		double cz = t.getZ();
		for (int i = 0; i < 10; i++) {
			level.addParticle(ParticleTypes.CRIT, cx + (r.nextDouble() - 0.5) * 0.6, cy + (r.nextDouble() - 0.5) * 0.8,
					cz + (r.nextDouble() - 0.5) * 0.6, (r.nextDouble() - 0.5) * 0.6, r.nextDouble() * 0.4,
					(r.nextDouble() - 0.5) * 0.6);
		}
		for (int i = 0; i < 6; i++) {
			level.addParticle(ParticleTypes.ENCHANTED_HIT, cx + (r.nextDouble() - 0.5) * 0.6, cy + (r.nextDouble() - 0.5) * 0.8,
					cz + (r.nextDouble() - 0.5) * 0.6, (r.nextDouble() - 0.5) * 0.4, r.nextDouble() * 0.3,
					(r.nextDouble() - 0.5) * 0.4);
		}
	}

	/** Every now and then a bright streak crosses the sky above the player. */
	private static void shootingStar(ClientLevel level, LocalPlayer p, RandomSource r) {
		if (r.nextInt(240) != 0) return;
		double ang = r.nextDouble() * Math.PI * 2.0;
		double d = 12.0 + r.nextDouble() * 10.0;
		double sx = p.getX() + Math.cos(ang) * d;
		double sz = p.getZ() + Math.sin(ang) * d;
		double sy = p.getY() + 18.0 + r.nextDouble() * 8.0;

		double dirAng = ang + Math.PI / 2.0 + (r.nextDouble() - 0.5);
		double dx = Math.cos(dirAng);
		double dz = Math.sin(dirAng);
		double dy = -0.35;

		for (int i = 0; i < 24; i++) {
			double t = i * 0.7;
			level.addParticle(ParticleTypes.END_ROD,
					sx + dx * t, sy + dy * t, sz + dz * t,
					dx * 0.35, dy * 0.35, dz * 0.35);
		}
	}
}
