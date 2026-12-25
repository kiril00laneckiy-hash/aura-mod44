package com.example.aura;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Starry-sky menu in the style of Pulse Visual: dark panel, category tabs, module rows with switches. */
public class AuraScreen extends Screen {

	private static final int PW = 440;
	private static final int PH = 318;
	private static final int SIDE = 80;
	private static final int ROW = 20;
	private static final int GAP = 3;
	private static final int ACCENT = 0xFF8B00FF;
	private static final int ACCENT_LIGHT = 0xFFB56AFF;
	private static final int BORDER = 0xFF3D1466;
	private static final int BG = 0xFF080808;
	private static final int PANEL = 0xFF101010;
	private static final int GREY = 0xFF8A8A8A;
	/** 0..1 hover animation of every row and tab. */
	private final float[] hover = new float[64];
	private final float[] tabHover = new float[8];
	private long lastFrame = System.currentTimeMillis();
	private static final String[] TABS = {"Бой", "Визуал", "Утилиты", "X-Ray"};

	private interface BoolGet { boolean get(); }
	private interface Act { void run(); }
	private interface StrGet { String get(); }

	private static final class Row {
		final String name;
		final String desc;
		final BoolGet state; // null for value rows
		final StrGet value;
		final Act click;

		Row(String name, String desc, BoolGet state, StrGet value, Act click) {
			this.name = name;
			this.desc = desc;
			this.state = state;
			this.value = value;
			this.click = click;
		}
	}

	private static int tab = 0;
	private int px, py;
	public AuraScreen() {
		super(Component.literal("Aura Mod 6"));
	}

	private List<Row> rows() {
		List<Row> l = new ArrayList<>();
		if (tab == 0) {
			l.add(new Row("Килаура + автонаводка", "Бьёт и наводится сам (R)",
					() -> AuraClient.killAura, null, () -> AuraClient.killAura = !AuraClient.killAura));
			l.add(new Row("Ranch", "ТП вокруг цели и удар",
					() -> AuraClient.ranch, null, () -> AuraClient.ranch = !AuraClient.ranch));
			l.add(new Row("PvP режим", "",
					() -> AuraClient.ranch && AuraClient.autoTotem && AuraClient.autoGapple, null, () -> {
						boolean on = !AuraClient.ranch;
						AuraClient.ranch = on;
						if (on) {
							AuraClient.autoTotem = true;
							AuraClient.autoGapple = true;
						}
					}));
			l.add(new Row("Автокликер", "",
					() -> Clicker.enabled, null, () -> Clicker.enabled = !Clicker.enabled));
			l.add(new Row("Кликов в сек", "",
					null, () -> String.valueOf(Clicker.cps), () -> Clicker.nextSpeed()));
			l.add(new Row("Бинд PvP", "",
					null, () -> bindText(5), () -> Tools.armListen(5)));
			l.add(new Row("Авто-булава", "Держи бинд (Esc - убрать)",
					null, () -> bindText(4), () -> Tools.armListen(4)));
			l.add(new Row("Погоня", "W: бежит к цели зигзагом",
					() -> AuraClient.chase, null, () -> AuraClient.chase = !AuraClient.chase));
			l.add(new Row("Авто-щит (импульсы)", "Вместе с килаурой, клавиша R",
					() -> AuraClient.autoShield, null, () -> AuraClient.autoShield = !AuraClient.autoShield));
			l.add(new Row("Бить из-под щита", "Не опускать щит при ударе (тест)",
					() -> AuraClient.shieldWhileHit, null, () -> AuraClient.shieldWhileHit = !AuraClient.shieldWhileHit));
			l.add(new Row("Авто-тотем", "Тотем в руку при HP < 3 сердец",
					() -> AuraClient.autoTotem, null, () -> AuraClient.autoTotem = !AuraClient.autoTotem));
			l.add(new Row("Авто-яблоко", "Яблоко при HP <= 4, раз в 15 с",
					() -> AuraClient.autoGapple, null, () -> AuraClient.autoGapple = !AuraClient.autoGapple));
			l.add(new Row("Отскок после удара", "Шаг назад из зоны ударов врага",
					() -> AuraClient.backstep, null, () -> AuraClient.backstep = !AuraClient.backstep));
			l.add(new Row("Триггербот", "Бьёт игрока под прицелом",
					() -> AuraClient.triggerBot, null, () -> AuraClient.triggerBot = !AuraClient.triggerBot));
			l.add(new Row("Авто-топор", "Сбивает щит противника",
					() -> AuraClient.autoAxe, null, () -> AuraClient.autoAxe = !AuraClient.autoAxe));
			l.add(new Row("Анти-мисс", "Клик мимо тоже бьёт врага рядом",
					() -> AuraClient.antiMiss, null, () -> AuraClient.antiMiss = !AuraClient.antiMiss));
			l.add(new Row("Большой хитбокс", "Попадание даже мимо скина",
					() -> AuraClient.bigHitbox, null, () -> AuraClient.bigHitbox = !AuraClient.bigHitbox));
			l.add(new Row("Размер хитбокса", "Во сколько раз шире скина",
					null, () -> "x" + Math.round((0.6f + 2f * AuraClient.hitboxMargin) / 0.6f), () -> {
						AuraClient.hitboxMargin += 0.6f;
						if (AuraClient.hitboxMargin > 3.1f) AuraClient.hitboxMargin = 0.6f;
					}));
			l.add(new Row("Дистанция", "Нажми, чтобы менять",
					null, () -> String.valueOf(AuraClient.range), () -> {
						AuraClient.range += 0.5;
						if (AuraClient.range > 6.0) AuraClient.range = 3.0;
					}));
		} else if (tab == 2) {
			l.add(new Row("Авто-кристалл", "Обсидиан + кристалл + взрыв",
					null, () -> bindText(1), () -> Tools.armListen(1)));
			l.add(new Row("Пополнить зелья", "Сила, скорость, лечение в хотбар",
					null, () -> bindText(2), () -> Tools.armListen(2)));
			l.add(new Row("Бросок зелий", "Сила и скорость себе под ноги",
					null, () -> bindText(3), () -> Tools.armListen(3)));
		} else if (tab == 3) {
			l.add(new Row("X-Ray", "Руды видно сквозь блоки",
					() -> XRay.enabled, null, () -> { XRay.enabled = !XRay.enabled; XRay.rescan(); }));
			for (int i = 0; i < XRay.NAMES.length; i++) {
				final int n = i;
				l.add(new Row(XRay.NAMES[i], "Подсвечивать",
						() -> XRay.selected[n], null, () -> { XRay.selected[n] = !XRay.selected[n]; XRay.rescan(); }));
			}
		} else {
			l.add(new Row("Подсветка игроков", "Свечение сквозь стены",
					() -> AuraClient.highlight, null, () -> AuraClient.highlight = !AuraClient.highlight));
			l.add(new Row("Меч", "Меч и инструменты меньше",
					() -> AuraClient.swordTweak, null, () -> AuraClient.swordTweak = !AuraClient.swordTweak));
			l.add(new Row("Щит и огонь ниже", "Не закрывают экран",
					() -> AuraClient.handsTweak, null, () -> AuraClient.handsTweak = !AuraClient.handsTweak));
			l.add(new Row("Прочность брони", "Проценты справа от хотбара",
					() -> AuraClient.armorHud, null, () -> AuraClient.armorHud = !AuraClient.armorHud));
			l.add(new Row("Инфо о цели", "Имя и здоровье цели на экране",
					() -> AuraClient.targetHud, null, () -> AuraClient.targetHud = !AuraClient.targetHud));
			l.add(new Row("Эффект удара", "Искры на цели при ударе",
					() -> AuraClient.hitFx, null, () -> AuraClient.hitFx = !AuraClient.hitFx));
			l.add(new Row("Ночное зрение", "Светло везде (только у тебя)",
					() -> AuraClient.nightVision, null, () -> AuraClient.nightVision = !AuraClient.nightVision));
			l.add(new Row("Линии к игрокам", "Нити от тебя к игрокам",
					() -> AuraClient.radar, null, () -> AuraClient.radar = !AuraClient.radar));
			l.add(new Row("Инфо-панель", "FPS, пинг и координаты",
					() -> AuraClient.infoHud, null, () -> AuraClient.infoHud = !AuraClient.infoHud));
			l.add(new Row("Счётчик попаданий", "Сколько ударов реально попало",
					() -> AuraClient.comboHud, null, () -> AuraClient.comboHud = !AuraClient.comboHud));
			l.add(new Row("Шлейф", "Фиолетовый след за тобой",
					() -> AuraClient.trail, null, () -> AuraClient.trail = !AuraClient.trail));
			l.add(new Row("Список модулей", "Что включено, справа вверху",
					() -> AuraClient.moduleList, null, () -> AuraClient.moduleList = !AuraClient.moduleList));
			l.add(new Row("Китайская шляпа", "",
					() -> Visuals.hat, null, () -> Visuals.hat = !Visuals.hat));
			l.add(new Row("Кольцо на цели", "",
					() -> Visuals.ring, null, () -> Visuals.ring = !Visuals.ring));
			l.add(new Row("Клавиши", "",
					() -> Visuals.keys, null, () -> Visuals.keys = !Visuals.keys));
			l.add(new Row("Свой прицел", "",
					() -> Visuals.crosshair, null, () -> Visuals.crosshair = !Visuals.crosshair));
			l.add(new Row("Нимб", "",
					() -> Visuals.halo, null, () -> Visuals.halo = !Visuals.halo));
			l.add(new Row("Круги прыжка", "",
					() -> Visuals.jumpRings, null, () -> Visuals.jumpRings = !Visuals.jumpRings));
			l.add(new Row("Крылья", "Чёрно-фиолетовые крылья",
					() -> AuraClient.wings, null, () -> AuraClient.wings = !AuraClient.wings));
			l.add(new Row("Тип крыльев", "Нажми, чтобы выбрать",
					null, () -> VisualFx.WING_NAMES[Math.floorMod(AuraClient.wingStyle, VisualFx.WING_NAMES.length)],
					() -> AuraClient.wingStyle = (AuraClient.wingStyle + 1) % VisualFx.WING_NAMES.length));
			l.add(new Row("Фиолетовое небо", "Луна, звёзды, без облаков",
					() -> AuraClient.nightSky, null, () -> AuraClient.nightSky = !AuraClient.nightSky));
			l.add(new Row("Туман", "Настоящий туман вдали",
					() -> AuraClient.fog, null, () -> AuraClient.fog = !AuraClient.fog));
			l.add(new Row("Звездопад", "Падающие звёзды",
					() -> AuraClient.stars, null, () -> AuraClient.stars = !AuraClient.stars));
		}
		return l;
	}

	private static String bindText(int which) {
		if (Tools.listening == which) return "нажми клавишу...";
		int k = which == 1 ? Tools.crystalKey : which == 2 ? Tools.refillKey : which == 3 ? Tools.throwKey : which == 4 ? Tools.maceKey : Tools.pvpKey;
		return Tools.keyName(k);
	}

	@Override
	protected void init() {
		px = (this.width - PW) / 2;
		py = (this.height - PH) / 2;

		// invisible buttons: they only catch clicks, everything is drawn in render()
		for (int i = 0; i < TABS.length; i++) {
			final int idx = i;
			Button b = Button.builder(Component.empty(), x -> {
				tab = idx;
				this.rebuildWidgets();
			}).bounds(px + 6, py + 44 + i * 24, SIDE - 12, 20).build();
			b.setAlpha(0.0f);
			this.addRenderableWidget(b);
		}

		int rw = (PW - SIDE - 28 - 8) / 2;
		int idx = 0;
		for (Row row : rows()) {
			int cx = px + SIDE + 14 + (idx % 2) * (rw + 8);
			int cy = py + 30 + (idx / 2) * (ROW + GAP);
			Button b = Button.builder(Component.empty(), x -> row.click.run())
					.bounds(cx, cy, rw, ROW).build();
			b.setAlpha(0.0f);
			this.addRenderableWidget(b);
			idx++;
		}
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float partial) {
		Tools.pollListen();
		super.render(g, mx, my, partial);
		long now = System.currentTimeMillis();
		float step = Math.min(1.0f, (now - lastFrame) / 150.0f);
		lastFrame = now;

		// ---- panel ----
		glow(g, px, py, PW, PH, 0.7f);
		g.fill(px - 1, py - 1, px + PW + 1, py + PH + 1, BORDER);
		g.fill(px, py, px + PW, py + PH, BG);
		// purple-black starry sky inside the menu
		g.fillGradient(px, py, px + PW, py + PH, 0xFF46207A, 0xFF1D1033);
		for (int i = 0; i < 110; i++) {
			int sx = px + Math.floorMod(i * 7919, PW - 2);
			int sy = py + Math.floorMod(i * 104729, PH - 2);
			float tw = 0.35f + 0.65f * (float) Math.abs(Math.sin(now / 900.0 + i));
			int size = i % 11 == 0 ? 2 : 1;
			g.fill(sx, sy, sx + size, sy + size, alpha(i % 3 == 0 ? ACCENT_LIGHT : 0xFFFFFFFF, tw));
		}
		g.fill(px, py, px + SIDE, py + PH, 0x66503080);
		g.fill(px + SIDE, py, px + SIDE + 1, py + PH, BORDER);
		g.fillGradient(px, py, px + PW, py + 2, ACCENT_LIGHT, ACCENT);

		g.drawString(this.font, "AURA", px + 16, py + 16, 0xFFFFFFFF);
		g.drawString(this.font, "Mod 6", px + 16, py + 28, GREY);

		for (int i = 0; i < TABS.length; i++) {
			int ty = py + 44 + i * 24;
			boolean sel = i == tab;
			boolean hov = mx >= px + 6 && mx < px + SIDE - 6 && my >= ty && my < ty + 20;
			tabHover[i] = approach(tabHover[i], hov ? 1.0f : 0.0f, step);
			if (sel) {
				glow(g, px + 6, ty, SIDE - 12, 20, 1.0f);
				g.fillGradient(px + 6, ty, px + SIDE - 6, ty + 20, ACCENT, BORDER);
			} else {
				g.fill(px + 6, ty, px + SIDE - 6, ty + 20, 0xFF33264D);
				g.fill(px + 6, ty, px + SIDE - 6, ty + 20, alpha(ACCENT, tabHover[i] * 0.3f));
			}
			g.drawString(this.font, TABS[i], px + 14, ty + 6, sel ? 0xFFFFFFFF : GREY);
		}

		// ---- module rows ----
		int rx0 = px + SIDE + 14;
		int rw = (PW - SIDE - 28 - 8) / 2;
		g.drawString(this.font, TABS[tab], rx0, py + 12, 0xFFFFFFFF);
		int idx = 0;
		for (Row row : rows()) {
			int rx = rx0 + (idx % 2) * (rw + 8);
			int y = py + 30 + (idx / 2) * (ROW + GAP);
			boolean hov = mx >= rx && mx < rx + rw && my >= y && my < y + ROW;
			hover[idx] = approach(hover[idx], hov ? 1.0f : 0.0f, step);
			boolean on = row.state != null && row.state.get();
			if (on) glow(g, rx, y, rw, ROW, 0.8f);
			g.fill(rx - 1, y - 1, rx + rw + 1, y + ROW + 1, on ? ACCENT : BORDER);
			g.fill(rx, y, rx + rw, y + ROW, 0xD92C1F45);
			if (on) g.fillGradient(rx, y, rx + rw, y + ROW, 0x668B00FF, 0x333D1466);
			g.fill(rx, y, rx + rw, y + ROW, alpha(ACCENT_LIGHT, hover[idx] * 0.18f));
			g.drawString(this.font, this.font.plainSubstrByWidth(row.name, rw - 44), rx + 8, y + 6,
					on || hov ? 0xFFFFFFFF : 0xFFB0B0B0);

			if (row.state != null) {
				int sx = rx + rw - 38;
				int sy = y + 4;
				g.fill(sx, sy, sx + 28, sy + 12, on ? ACCENT : 0xFF2A2A2A);
				int kx = on ? sx + 17 : sx + 1;
				g.fill(kx, sy + 1, kx + 10, sy + 11, on ? 0xFFFFFFFF : GREY);
			} else if (row.value != null) {
				String v = row.value.get();
				g.drawString(this.font, v, rx + rw - 12 - this.font.width(v), y + 6, ACCENT_LIGHT);
			}
			idx++;
		}

		g.drawString(this.font, "Right Shift — меню   |   R — килаура", rx0, py + PH - 12, GREY);
	}

	private static float approach(float value, float goal, float step) {
		return value < goal ? Math.min(goal, value + step) : Math.max(goal, value - step);
	}

	private static int alpha(int color, float a) {
		return ((int) (255 * a) << 24) | (color & 0xFFFFFF);
	}

	/** Soft purple light around a rectangle: three fading rings. */
	private static void glow(GuiGraphics g, int x, int y, int w, int h, float strength) {
		for (int i = 1; i <= 3; i++) {
			int c = alpha(ACCENT, strength * (0.22f - 0.06f * i));
			g.fill(x - i, y - i, x + w + i, y - i + 1, c);
			g.fill(x - i, y + h + i - 1, x + w + i, y + h + i, c);
			g.fill(x - i, y - i + 1, x - i + 1, y + h + i - 1, c);
			g.fill(x + w + i - 1, y - i + 1, x + w + i, y + h + i - 1, c);
		}
	}

	/** No dimming or blur around the menu. */
	@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
