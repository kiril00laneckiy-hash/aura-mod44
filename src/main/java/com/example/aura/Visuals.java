package com.example.aura;

import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/** China hat, ring around the nearest player and keystrokes. */
public final class Visuals {

	public static boolean hat = false;
	public static boolean ring = false;
	public static boolean keys = false;

	public static boolean crosshair = false;
	public static boolean halo = false;
	public static boolean jumpRings = false;

	/** Places we jumped from, with the time of the jump. */
	private static final java.util.List<Vec3> jumps = new java.util.ArrayList<>();
	private static final java.util.List<Long> jumpTimes = new java.util.ArrayList<>();
	private static boolean wasOnGround = true;

	private Visuals() {
	}

	public static void render(GuiGraphics g, float partial) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer me = mc.player;
		if (me == null || mc.level == null || mc.screen != null) return;
		if (keys) keystrokes(g, mc);
		CameraType cam = mc.options.getCameraType();
		if (crosshair && cam == CameraType.FIRST_PERSON) {
			// rotating purple cross around the normal crosshair
			int cx = mc.getWindow().getGuiScaledWidth() / 2;
			int cy = mc.getWindow().getGuiScaledHeight() / 2;
			double turn = System.currentTimeMillis() / 500.0;
			for (int i = 0; i < 4; i++) {
				double a = turn + i * Math.PI / 2;
				for (int r = 5; r <= 9; r++) {
					int x = cx + (int) Math.round(Math.cos(a) * r);
					int y = cy + (int) Math.round(Math.sin(a) * r);
					g.fill(x, y, x + 1, y + 1, 0xFFB56AFF);
				}
			}
		}
		ArmorHud.updateFov(mc, me, partial);

		if (hat && cam != CameraType.FIRST_PERSON && !me.isInvisible()) {
			Vec3 base = me.getPosition(partial).add(0, me.getBbHeight() + 0.02, 0);
			Vec3 top = base.add(0, 0.32, 0);
			for (int i = 0; i < 24; i++) {
				double a = i * Math.PI / 12, b = (i + 1) * Math.PI / 12;
				Vec3 p = base.add(Math.cos(a) * 0.6, 0, Math.sin(a) * 0.6);
				Vec3 q = base.add(Math.cos(b) * 0.6, 0, Math.sin(b) * 0.6);
				edge(g, mc, me, p, q, partial, 0xFF8B00FF);
				edge(g, mc, me, p, top, partial, 0xFFB56AFF);
			}
		}

		if (halo && cam != CameraType.FIRST_PERSON && !me.isInvisible()) {
			double bob = Math.sin(System.currentTimeMillis() / 400.0) * 0.04;
			circle(g, mc, me, me.getPosition(partial).add(0, me.getBbHeight() + 0.45 + bob, 0), 0.32, partial, 0xFFB56AFF);
		}

		if (jumpRings) {
			long now = System.currentTimeMillis();
			if (wasOnGround && !me.onGround() && me.getDeltaMovement().y > 0) {
				jumps.add(me.getPosition(partial).with(net.minecraft.core.Direction.Axis.Y, me.yo));
				jumpTimes.add(now);
			}
			wasOnGround = me.onGround();
			while (!jumpTimes.isEmpty() && now - jumpTimes.get(0) > 900) {
				jumps.remove(0);
				jumpTimes.remove(0);
			}
			for (int i = 0; i < jumps.size(); i++) {
				double age = (now - jumpTimes.get(i)) / 900.0;
				int alpha = (int) (255 * (1.0 - age));
				circle(g, mc, me, jumps.get(i).add(0, 0.05, 0), 0.3 + age * 1.2, partial, (alpha << 24) | 0x8B00FF);
			}
		}

		if (ring) {
			// a ring on every player nearby
			double lift = (Math.sin(System.currentTimeMillis() / 300.0) + 1) / 2;
			for (AbstractClientPlayer o : mc.level.players()) {
				if (o == me || !o.isAlive() || o.isSpectator() || o.isInvisible()
						|| me.distanceTo(o) > AuraClient.followRange * 4) continue;
				circle(g, mc, me, o.getPosition(partial).add(0, lift * o.getBbHeight(), 0), 0.7, partial, 0xFFB56AFF);
			}
		}
	}

	private static void circle(GuiGraphics g, Minecraft mc, LocalPlayer me, Vec3 c, double r, float partial, int color) {
		for (int i = 0; i < 32; i++) {
			double a = i * Math.PI / 16, b = (i + 1) * Math.PI / 16;
			edge(g, mc, me, c.add(Math.cos(a) * r, 0, Math.sin(a) * r),
					c.add(Math.cos(b) * r, 0, Math.sin(b) * r), partial, color);
		}
	}

	private static void edge(GuiGraphics g, Minecraft mc, LocalPlayer me, Vec3 a, Vec3 b, float partial, int color) {
		double[] p = ArmorHud.project(mc, me, a, partial);
		double[] q = ArmorHud.project(mc, me, b, partial);
		if (p[2] < 0.3 || q[2] < 0.3) return;
		ArmorHud.line(g, p, q, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(), color);
	}

	/** WASD and space, left side of the screen. */
	private static void keystrokes(GuiGraphics g, Minecraft mc) {
		int x = 6;
		int y = mc.getWindow().getGuiScaledHeight() / 2;
		key(g, mc, mc.options.keyUp, "W", x + 19, y, 17);
		key(g, mc, mc.options.keyLeft, "A", x, y + 19, 17);
		key(g, mc, mc.options.keyDown, "S", x + 19, y + 19, 17);
		key(g, mc, mc.options.keyRight, "D", x + 38, y + 19, 17);
		key(g, mc, mc.options.keyJump, "SPACE", x, y + 38, 55);
	}

	private static void key(GuiGraphics g, Minecraft mc, KeyMapping k, String name, int x, int y, int w) {
		g.fill(x, y, x + w, y + 17, k.isDown() ? 0xD08B00FF : 0x90101010);
		g.drawString(mc.font, name, x + (w - mc.font.width(name)) / 2 + 1, y + 5, 0xFFFFFFFF);
	}
}
