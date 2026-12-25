package com.example.aura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/** Armor durability (icon + percent) to the right of the hotbar. */
public final class ArmorHud {

	private static final EquipmentSlot[] SLOTS = {
			EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	private ArmorHud() {
	}

	public static void render(GuiGraphics g) {
		if (!AuraClient.armorHud) return;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || p.isSpectator()) return;

		int w = mc.getWindow().getGuiScaledWidth();
		int h = mc.getWindow().getGuiScaledHeight();
		int x = w / 2 + 122;
		// bottom piece (boots) at hotbar level, the rest stacked above it
		for (int i = 0; i < SLOTS.length; i++) {
			ItemStack stack = p.getItemBySlot(SLOTS[i]);
			if (stack.isEmpty()) continue;
			int y = h - 22 + (i - 3) * 17;
			g.renderItem(stack, x, y);
			if (stack.isDamageableItem()) {
				int max = stack.getMaxDamage();
				int left = max - stack.getDamageValue();
				int percent = Math.max(0, Math.min(100, Math.round(left * 100.0f / max)));
				int color = 0xFF8B00FF;
				g.drawString(mc.font, percent + "%", x + 19, y + 4, color);
			}
		}
	}

	/** Target info: name and a health bar under the crosshair while the aura has a target. */
	public static void renderTarget(GuiGraphics g, net.minecraft.client.player.AbstractClientPlayer t) {
		if (!AuraClient.targetHud || t == null || !t.isAlive()) return;
		Minecraft mc = Minecraft.getInstance();
		int w = mc.getWindow().getGuiScaledWidth();
		int h = mc.getWindow().getGuiScaledHeight();
		int x = w / 2 + 24;
		int y = h / 2 + 18;
		int pw = 124;
		float hp = Math.max(0.0f, t.getHealth());
		float max = Math.max(1.0f, t.getMaxHealth());
		float ratio = Math.min(1.0f, hp / max);

		g.fill(x - 1, y - 1, x + pw + 1, y + 31, 0xFF3D1466);
		g.fill(x, y, x + pw, y + 30, 0xE0101010);
		g.drawString(mc.font, mc.font.plainSubstrByWidth(t.getName().getString(), pw - 10), x + 5, y + 4, 0xFFFFFFFF);
		g.fill(x + 5, y + 16, x + pw - 5, y + 22, 0xFF2A2A2A);
		int color = ratio > 0.35f ? 0xFF8B00FF : 0xFFB56AFF;
		g.fill(x + 5, y + 16, x + 5 + (int) ((pw - 10) * ratio), y + 22, color);
		g.drawString(mc.font, String.format("%.1f / %.0f", hp, max), x + 5, y + 22 - 0 + 1, 0xFFA9A7CC);
	}

	/**
	 * Projects a world position to the screen using our own view angles (first person only).
	 * Returns {screenX, screenY, depth}; depth < 0 means the point is behind us (x / y are then mirrored,
	 * so they still point in the right direction).
	 */
	static double[] project(Minecraft mc, LocalPlayer me, net.minecraft.world.phys.Vec3 pos, float partial) {
		int w = mc.getWindow().getGuiScaledWidth();
		int h = mc.getWindow().getGuiScaledHeight();
		net.minecraft.world.phys.Vec3 eye = me.getEyePosition(partial);
		double yaw = Math.toRadians(me.getViewYRot(partial));
		double pitch = Math.toRadians(me.getViewXRot(partial));
		// front view: the camera stands in front of us and looks back
		if (mc.options.getCameraType() == net.minecraft.client.CameraType.THIRD_PERSON_FRONT) {
			yaw += Math.PI;
			pitch = -pitch;
		}
		double hx = -Math.sin(yaw), hz = Math.cos(yaw);
		double fx = hx * Math.cos(pitch), fy = -Math.sin(pitch), fz = hz * Math.cos(pitch);
		double rx = -Math.cos(yaw), rz = -Math.sin(yaw);
		if (mc.options.getCameraType() != net.minecraft.client.CameraType.FIRST_PERSON) {
			// the camera is up to 4 blocks behind the eyes, closer when a wall is in the way
			net.minecraft.world.phys.Vec3 cam = eye.add(-fx * 4.0, -fy * 4.0, -fz * 4.0);
			eye = mc.level.clip(new net.minecraft.world.level.ClipContext(eye, cam,
					net.minecraft.world.level.ClipContext.Block.VISUAL,
					net.minecraft.world.level.ClipContext.Fluid.NONE, me)).getLocation();
		}
		double ux = hx * Math.sin(pitch), uy = Math.cos(pitch), uz = hz * Math.sin(pitch);
		double tanHalf = Math.tan(Math.toRadians(mc.options.fov().get() * curFovMod) / 2.0);
		double aspect = w / (double) h;

		double dx = pos.x - eye.x, dy = pos.y - eye.y, dz = pos.z - eye.z;
		double z = dx * fx + dy * fy + dz * fz;
		double x = dx * rx + dz * rz;
		double y = dx * ux + dy * uy + dz * uz;
		double zz = Math.max(Math.abs(z), 0.3);
		double sx = w / 2.0 + (x / zz) / (tanHalf * aspect) * (w / 2.0) * (z < 0 ? -1 : 1);
		double sy = h / 2.0 - (y / zz) / tanHalf * (h / 2.0) * (z < 0 ? -1 : 1);
		return new double[] {sx, sy, z};
	}

	private static double curFovMod = 1.0;
	private static float fovOld = 1.0f, fovNow = 1.0f;
	private static int fovTick = -1;

	/** The FOV the game really uses: sprinting / speed effects widen it (same formula as vanilla). */
	static void updateFov(Minecraft mc, LocalPlayer me, float partial) {
		if (me.tickCount != fovTick) {
			fovTick = me.tickCount;
			float walk = me.getAbilities().getWalkingSpeed();
			float f = 1.0f;
			if (me.getAbilities().flying) f *= 1.1f;
			double speed = me.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
			if (walk == 0.0f || Float.isNaN(walk) || Float.isInfinite(walk)) {
				f = 1.0f;
			} else {
				f *= (float) ((speed / walk + 1.0) / 2.0);
			}
			float eff = mc.options.fovEffectScale().get().floatValue();
			f = net.minecraft.util.Mth.lerp(eff, 1.0f, f);
			fovOld = fovNow;
			fovNow += (f - fovNow) * 0.5f;
		}
		curFovMod = net.minecraft.util.Mth.lerp(partial, fovOld, fovNow);
	}

	/** Pixel heart: 7 x 6. */
	private static final String[] HEART = {
			".XX.XX.",
			"XXXXXXX",
			"XXXXXXX",
			".XXXXX.",
			"..XXX..",
			"...X..."};

	/** mode: 0 = empty, 1 = half, 2 = full */
	private static void heart(GuiGraphics g, int x, int y, int mode) {
		for (int row = 0; row < HEART.length; row++) {
			for (int col = 0; col < 7; col++) {
				if (HEART[row].charAt(col) != 'X') continue;
				int c;
				if (mode == 2 || (mode == 1 && col < 4)) {
					c = 0xFF8B00FF;
				} else {
					c = 0xFF2A2A2A;
				}
				g.fill(x + col, y + row, x + col + 1, y + row + 1, c);
			}
		}
	}

	/** Hearts above every other player: the filled part of 10 hearts follows his health. */
	public static void renderHpBars(GuiGraphics g, float partial) {
		if (!AuraClient.hpBars) return;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer me = mc.player;
		if (me == null || mc.level == null || !mc.options.getCameraType().isFirstPerson()) return;
		int w = mc.getWindow().getGuiScaledWidth();
		int h = mc.getWindow().getGuiScaledHeight();

		for (net.minecraft.client.player.AbstractClientPlayer o : mc.level.players()) {
			if (o == me || !o.isAlive() || o.isSpectator()) continue;
			net.minecraft.world.phys.Vec3 pos = o.getPosition(partial);
			if (pos.distanceToSqr(me.position()) > 64.0 * 64.0) continue;
			if (!me.hasLineOfSight(o)) continue; // not through walls
			double[] sp = project(mc, me, new net.minecraft.world.phys.Vec3(pos.x, pos.y + o.getBbHeight() + 0.35, pos.z), partial);
			if (sp[2] < 0.3) continue; // behind us
			int sx = (int) sp[0];
			int sy = (int) sp[1];
			if (sx < -90 || sx > w + 90 || sy < -20 || sy > h + 20) continue;

			float ratio = Math.min(1.0f, Math.max(0.0f, o.getHealth() / Math.max(1.0f, o.getMaxHealth())));
			float filled = ratio * 10.0f;
			int x0 = sx - 40; // 10 hearts x 8 px
			for (int i = 0; i < 10; i++) {
				int mode = i + 1 <= filled + 0.01f ? 2 : (i + 0.5f <= filled ? 1 : 0);
				heart(g, x0 + i * 8, sy, mode);
			}
		}
	}

	/** Outlines of the found ores, drawn over everything (so they are seen through blocks). */
	public static void renderXray(GuiGraphics g, float partial) {
		if (!XRay.enabled) return;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer me = mc.player;
		if (me == null || mc.level == null || !mc.options.getCameraType().isFirstPerson()) return;
		updateFov(mc, me, partial);
		int w = mc.getWindow().getGuiScaledWidth();
		int h = mc.getWindow().getGuiScaledHeight();
		for (XRay.Ore ore : XRay.found) {
			double[][] c = new double[8][];
			boolean visible = true;
			for (int i = 0; i < 8; i++) {
				c[i] = project(mc, me, new net.minecraft.world.phys.Vec3(ore.pos().getX() + (i & 1),
						ore.pos().getY() + ((i >> 1) & 1), ore.pos().getZ() + ((i >> 2) & 1)), partial);
				if (c[i][2] < 0.3) visible = false;
			}
			if (!visible) continue;
			// cube edges: corners that differ in exactly one bit
			for (int a = 0; a < 8; a++) {
				for (int bit = 1; bit < 8; bit <<= 1) {
					if ((a & bit) == 0) line(g, c[a], c[a | bit], w, h, ore.color());
				}
			}
		}
	}

	static void line(GuiGraphics g, double[] a, double[] b, int w, int h, int color) {
		double dx = b[0] - a[0], dy = b[1] - a[1];
		int steps = (int) Math.min(Math.max(Math.abs(dx), Math.abs(dy)), 400);
		for (int i = 0; i <= steps; i++) {
			int x = (int) (a[0] + dx * i / Math.max(1, steps));
			int y = (int) (a[1] + dy * i / Math.max(1, steps));
			if (x >= 0 && y >= 0 && x < w && y < h) g.fill(x, y, x + 1, y + 1, color);
		}
	}

	// wing silhouettes: {u = outwards, v = up}, shoulder at (0, 0)
	private static final double[][] BAT = {{0, 0}, {0.35, 0.35}, {0.8, 0.6}, {1.3, 0.85}, {1.25, 0.45}, {1.4, -0.05},
			{1.05, 0.08}, {1.0, -0.5}, {0.7, -0.2}, {0.5, -0.7}, {0.3, -0.3}, {0, -0.35}};
	private static final double[][] ANGEL = {{0, 0}, {0.3, 0.45}, {0.7, 0.72}, {1.15, 0.85}, {1.5, 0.75}, {1.25, 0.5},
			{1.4, 0.3}, {1.08, 0.18}, {1.15, -0.08}, {0.82, -0.15}, {0.84, -0.45}, {0.52, -0.38}, {0.48, -0.7},
			{0.22, -0.45}, {0, -0.3}};

	// demon: sharp horns on top and long ragged spikes below
	private static final double[][] DEMON = {{0, 0}, {0.3, 0.5}, {0.7, 0.75}, {0.85, 1.15}, {0.98, 0.75}, {1.55, 0.6},
			{1.15, 0.3}, {1.35, -0.4}, {0.9, -0.1}, {0.85, -0.85}, {0.55, -0.3}, {0.35, -0.75}, {0.22, -0.25}, {0, -0.35}};

	/** Solid wings behind the back, only in the third-person view from behind. */
	public static void renderWings(GuiGraphics g, float partial) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer me = mc.player;
		if (!AuraClient.wings || me == null || mc.screen != null || me.isInvisible()
				|| mc.options.getCameraType() == net.minecraft.client.CameraType.FIRST_PERSON) return;
		updateFov(mc, me, partial);
		int style = Math.floorMod(AuraClient.wingStyle, VisualFx.WING_NAMES.length);
		double[][] shape = style == 2 ? ANGEL : style == 1 ? DEMON : BAT;
		int fill = style == 2 ? 0xD0D9B8FF : style == 1 ? 0xC0C026D3 : 0xD0140A24;
		int edge = style == 2 ? 0xFFB56AFF : style == 1 ? 0xFFF5A8FF : 0xFF8B00FF;
		double yaw = Math.toRadians(net.minecraft.util.Mth.rotLerp(partial, me.yBodyRotO, me.yBodyRot));
		double flap = 0.35 + 0.25 * Math.sin((me.tickCount + partial) * 0.12);
		net.minecraft.world.phys.Vec3 base = me.getPosition(partial).add(0, me.isCrouching() ? 1.05 : 1.3, 0);
		int w = mc.getWindow().getGuiScaledWidth();
		int h = mc.getWindow().getGuiScaledHeight();
		// seen from the front the body must hide the wings: screen rectangles of head, torso and legs
		java.util.List<double[]> mask = new java.util.ArrayList<>();
		if (mc.options.getCameraType() == net.minecraft.client.CameraType.THIRD_PERSON_FRONT) {
			net.minecraft.world.phys.Vec3 feet = me.getPosition(partial);
			double down = me.isCrouching() ? 0.25 : 0.0;
			addBox(mask, mc, me, feet, yaw, 0.25, 0.13, 0.0, 0.75, partial);
			addBox(mask, mc, me, feet, yaw, 0.47, 0.13, 0.7 - down, 1.42 - down, partial);
			addBox(mask, mc, me, feet, yaw, 0.25, 0.25, 1.38 - down, 1.9 - down, partial);
		}
		for (int side = -1; side <= 1; side += 2) {
			double[][] pts = new double[shape.length][];
			boolean visible = true;
			for (int i = 0; i < shape.length; i++) {
				double out = 0.08 + shape[i][0] * Math.cos(flap);
				double back = 0.22 + shape[i][0] * Math.sin(flap);
				pts[i] = project(mc, me, base.add(-Math.cos(yaw) * side * out + Math.sin(yaw) * back,
						shape[i][1], -Math.sin(yaw) * side * out - Math.cos(yaw) * back), partial);
				if (pts[i][2] < 0.3) visible = false;
			}
			if (!visible) continue;
			fillPolygon(g, pts, w, h, fill, mask);
			for (int i = 0; i < pts.length; i++) maskedLine(g, pts[i], pts[(i + 1) % pts.length], w, h, edge, mask);
			// bones / feather ribs from the upper joint to the lower tips
			for (int i = 5; i < pts.length - 2; i += 2) maskedLine(g, pts[2], pts[i], w, h, edge, mask);
			maskedLine(g, pts[0], pts[2], w, h, edge, mask);
		}
	}

	/** Screen rectangle {x0, y0, x1, y1} around one body part (a box turned with the body). */
	private static void addBox(java.util.List<double[]> mask, Minecraft mc, LocalPlayer me,
			net.minecraft.world.phys.Vec3 feet, double yaw, double halfW, double halfD, double y0, double y1, float partial) {
		double[] r = {1e9, 1e9, -1e9, -1e9};
		for (int i = 0; i < 8; i++) {
			double a = (i & 1) == 0 ? -halfW : halfW;
			double b = (i & 2) == 0 ? -halfD : halfD;
			double[] s = project(mc, me, feet.add(Math.cos(yaw) * a - Math.sin(yaw) * b, (i & 4) == 0 ? y0 : y1,
					Math.sin(yaw) * a + Math.cos(yaw) * b), partial);
			if (s[2] < 0.3) return;
			r[0] = Math.min(r[0], s[0]);
			r[1] = Math.min(r[1], s[1]);
			r[2] = Math.max(r[2], s[0]);
			r[3] = Math.max(r[3], s[1]);
		}
		mask.add(r);
	}

	/** One row of pixels without the parts covered by the body. */
	private static void strip(GuiGraphics g, int x0, int x1, int y, int color, java.util.List<double[]> mask, int from) {
		for (int i = from; i < mask.size(); i++) {
			double[] r = mask.get(i);
			if (y < r[1] || y >= r[3] || x1 <= r[0] || x0 >= r[2]) continue;
			if (x0 < r[0]) strip(g, x0, (int) r[0], y, color, mask, i + 1);
			if (x1 > r[2]) strip(g, (int) Math.ceil(r[2]), x1, y, color, mask, i + 1);
			return;
		}
		if (x1 > x0) g.fill(x0, y, x1, y + 1, color);
	}

	private static void maskedLine(GuiGraphics g, double[] a, double[] b, int w, int h, int color, java.util.List<double[]> mask) {
		double dx = b[0] - a[0], dy = b[1] - a[1];
		int steps = (int) Math.min(Math.max(Math.abs(dx), Math.abs(dy)), 400);
		for (int i = 0; i <= steps; i++) {
			int x = (int) (a[0] + dx * i / Math.max(1, steps));
			int y = (int) (a[1] + dy * i / Math.max(1, steps));
			if (x >= 0 && y >= 0 && x < w && y < h) strip(g, x, x + 1, y, color, mask, 0);
		}
	}

	/** Scanline fill, one horizontal strip per screen row. */
	private static void fillPolygon(GuiGraphics g, double[][] p, int w, int h, int color, java.util.List<double[]> mask) {
		double min = h, max = 0;
		for (double[] v : p) {
			min = Math.min(min, v[1]);
			max = Math.max(max, v[1]);
		}
		double[] xs = new double[p.length];
		for (int y = Math.max(0, (int) min); y <= Math.min(h - 1, (int) max); y++) {
			double sy = y + 0.5;
			int n = 0;
			for (int i = 0; i < p.length; i++) {
				double[] a = p[i], b = p[(i + 1) % p.length];
				if ((a[1] <= sy) != (b[1] <= sy)) xs[n++] = a[0] + (sy - a[1]) / (b[1] - a[1]) * (b[0] - a[0]);
			}
			java.util.Arrays.sort(xs, 0, n);
			for (int i = 0; i + 1 < n; i += 2) {
				int x0 = Math.max(0, (int) Math.round(xs[i]));
				int x1 = Math.min(w, (int) Math.round(xs[i + 1]));
				if (x1 > x0) strip(g, x0, x1, y, color, mask, 0);
			}
		}
	}

	/** Thin lines from our head (the centre of the screen) to every other player. */
	public static void renderRadar(GuiGraphics g, float partial) {
		if (!AuraClient.radar) return;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer me = mc.player;
		if (me == null || mc.level == null || !mc.options.getCameraType().isFirstPerson()) return;
		int w = mc.getWindow().getGuiScaledWidth();
		int h = mc.getWindow().getGuiScaledHeight();
		updateFov(mc, me, partial);
		// the threads start at the top edge of the screen, in the middle
		double cx = w / 2.0;
		double cy = 0.0;

		for (net.minecraft.client.player.AbstractClientPlayer o : mc.level.players()) {
			if (o == me || !o.isAlive() || o.isSpectator()) continue;
			net.minecraft.world.phys.Vec3 pos = o.getPosition(partial);
			if (pos.distanceToSqr(me.position()) > 128.0 * 128.0) continue;
			double[] sp = project(mc, me, new net.minecraft.world.phys.Vec3(pos.x, pos.y + o.getBbHeight() * 0.5, pos.z), partial);
			double dx = sp[0] - cx;
			double dy = sp[1] - cy;
			double len = Math.sqrt(dx * dx + dy * dy);
			if (len < 6.0) continue;
			if (sp[2] < 0.0) continue; // behind us: no line
			// a player behind us or far outside the screen: the line stops at the edge
			int steps = (int) Math.min(len, Math.hypot(w, h));
			for (int i = 3; i < steps; i++) {
				int px = (int) (cx + dx / len * i);
				int py = (int) (cy + dy / len * i);
				if (px < 0 || py < 0 || px >= w || py >= h) break;
				g.fill(px, py, px + 1, py + 1, 0xB0B56AFF);
			}
		}
	}

	/** FPS, ping and coordinates in the top left corner. */
	public static void renderInfo(GuiGraphics g) {
		if (!AuraClient.infoHud) return;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer me = mc.player;
		if (me == null || mc.options.hideGui) return;
		int ping = 0;
		if (mc.getConnection() != null) {
			net.minecraft.client.multiplayer.PlayerInfo pi = mc.getConnection().getPlayerInfo(me.getUUID());
			if (pi != null) ping = pi.getLatency();
		}
		String[] lines = {
				"FPS: " + mc.getFps(),
				"Пинг: " + ping + " мс",
				String.format("XYZ: %.0f %.0f %.0f", me.getX(), me.getY(), me.getZ())};
		int wmax = 0;
		for (String l : lines) wmax = Math.max(wmax, mc.font.width(l));
		g.fill(3, 3, 3 + wmax + 8, 3 + lines.length * 11 + 4, 0x88101010);
		g.fill(3, 3, 5, 3 + lines.length * 11 + 4, 0xFF8B00FF);
		for (int i = 0; i < lines.length; i++) g.drawString(mc.font, lines[i], 9, 6 + i * 11, 0xFFE9D5FF, false);
	}

	/** Hit combo under the crosshair. */
	public static void renderCombo(GuiGraphics g) {
		if (!AuraClient.comboHud) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || VisualFx.combo <= 0) return;
		if (mc.level.getGameTime() - VisualFx.comboTime > 60) return;
		String t = "Попаданий: " + VisualFx.combo;
		int w = mc.getWindow().getGuiScaledWidth();
		int h = mc.getWindow().getGuiScaledHeight();
		g.drawString(mc.font, t, w / 2 - mc.font.width(t) / 2, h / 2 + 14, 0xFFB56AFF, true);
	}

	/** List of enabled modules in the top right corner. */
	public static void renderModules(GuiGraphics g) {
		if (!AuraClient.moduleList) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		java.util.List<String> names = new java.util.ArrayList<>();
		if (AuraClient.killAura) names.add("Килаура");
		if (AuraClient.ranch) names.add("Ranch");
		if (AuraClient.killAura && AuraClient.autoShield) names.add("Авто-щит");
		if (AuraClient.chase) names.add("Погоня");
		if (AuraClient.autoAxe) names.add("Авто-топор");
		if (AuraClient.autoTotem) names.add("Авто-тотем");
		if (AuraClient.autoGapple) names.add("Авто-яблоко");
		if (AuraClient.antiMiss) names.add("Анти-мисс");
		if (AuraClient.bigHitbox) names.add("Хитбокс");
		if (AuraClient.triggerBot) names.add("Триггербот");
		if (AuraClient.backstep) names.add("Отскок");
		if (AuraClient.nightVision) names.add("Ночное зрение");
		names.sort((a, b) -> mc.font.width(b) - mc.font.width(a));
		int w = mc.getWindow().getGuiScaledWidth();
		int y = 4;
		for (String n : names) {
			int tw = mc.font.width(n);
			g.fill(w - tw - 8, y - 1, w - 2, y + 10, 0x90080808);
			g.fill(w - 3, y - 1, w - 2, y + 10, 0xFF8B00FF);
			g.drawString(mc.font, n, w - tw - 6, y + 1, 0xFFC4B5FD);
			y += 11;
		}
	}
}
