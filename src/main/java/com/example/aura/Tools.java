package com.example.aura;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/**
 * Key-bound utilities: auto crystal, potion refill, potion throw under the feet.
 * Keys are read straight from GLFW (so they can be bound in the Aura menu to any key) and saved to a file.
 */
public final class Tools {
	private Tools() {}

	public static int crystalKey = -1;
	public static int refillKey = -1;
	public static int throwKey = -1;
	public static int maceKey = -1;
	public static int pvpKey = -1;

	/** 0 = nothing, 1 = crystal, 2 = refill, 3 = throw: which bind the menu is waiting a key for. */
	public static int listening = 0;
	private static final boolean[] downAtArm = new boolean[GLFW.GLFW_KEY_LAST + 1];

	private static boolean prevCrystal, prevRefill, prevThrow;

	// ---------------------------------------------------------------- keys

	public static boolean down(int key) {
		if (key < 0 || key > GLFW.GLFW_KEY_LAST) return false;
		long w = GLFW.glfwGetCurrentContext();
		return w != 0L && GLFW.glfwGetKey(w, key) == GLFW.GLFW_PRESS;
	}

	public static void armListen(int which) {
		listening = which;
		for (int k = 32; k <= GLFW.GLFW_KEY_LAST; k++) downAtArm[k] = down(k);
	}

	/** Called by the menu every frame while it waits for a key. */
	public static void pollListen() {
		if (listening == 0) return;
		for (int k = 32; k <= GLFW.GLFW_KEY_LAST; k++) {
			boolean d = down(k);
			if (d && !downAtArm[k]) {
				int val = k == GLFW.GLFW_KEY_ESCAPE ? -1 : k; // Esc clears the bind
				if (listening == 1) crystalKey = val;
				if (listening == 2) refillKey = val;
				if (listening == 3) throwKey = val;
				if (listening == 4) maceKey = val;
				if (listening == 5) pvpKey = val;
				listening = 0;
				save();
				return;
			}
			if (!d) downAtArm[k] = false;
		}
	}

	public static String keyName(int key) {
		if (key < 0) return "не задан";
		try {
			return com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString();
		} catch (Throwable t) {
			return "клавиша " + key;
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("auramod.properties");
	}

	public static void load() {
		try {
			Path f = file();
			if (!Files.exists(f)) return;
			Properties pr = new Properties();
			try (var in = Files.newInputStream(f)) {
				pr.load(in);
			}
			crystalKey = Integer.parseInt(pr.getProperty("crystal", "-1"));
			refillKey = Integer.parseInt(pr.getProperty("refill", "-1"));
			throwKey = Integer.parseInt(pr.getProperty("throw", "-1"));
			maceKey = Integer.parseInt(pr.getProperty("mace", "-1"));
			pvpKey = Integer.parseInt(pr.getProperty("pvp", "-1"));
		} catch (Throwable ignored) {
		}
	}

	public static void save() {
		try {
			Properties pr = new Properties();
			pr.setProperty("crystal", String.valueOf(crystalKey));
			pr.setProperty("refill", String.valueOf(refillKey));
			pr.setProperty("throw", String.valueOf(throwKey));
			pr.setProperty("mace", String.valueOf(maceKey));
			pr.setProperty("pvp", String.valueOf(pvpKey));
			try (var out = Files.newOutputStream(file())) {
				pr.store(out, "Aura Mod binds");
			}
		} catch (Throwable ignored) {
		}
	}

	// ---------------------------------------------------------------- tick

	/** Returns true while one of the sequences owns the player (the aura then waits). */
	public static boolean tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null || mc.gameMode == null) return false;

		boolean c = mc.screen == null && down(crystalKey);
		boolean r = mc.screen == null && down(refillKey);
		boolean t = mc.screen == null && down(throwKey);
		boolean pressC = c && !prevCrystal;
		boolean pressR = r && !prevRefill;
		boolean pressT = t && !prevThrow;
		prevCrystal = c;
		prevRefill = r;
		prevThrow = t;

		if (crystalStep < 0 && refillLeft == null) {
			if (pressC) startCrystal(mc);
			else if (pressR) startRefill(mc);
		}
		if (pressT && crystalStep < 0 && refillLeft == null) throwPotions(mc);

		boolean busy = false;
		if (crystalStep >= 0) busy |= crystalTick(mc);
		if (refillLeft != null) busy |= refillTick(mc);
		return busy;
	}

	private static void msg(Minecraft mc, String s) {
		if (mc.player != null) mc.player.displayClientMessage(Component.literal(s), true);
	}

	private static int hotbarSlot(LocalPlayer p, net.minecraft.world.item.Item item) {
		for (int i = 0; i < 9; i++) {
			if (p.getInventory().getItem(i).is(item)) return i;
		}
		return -1;
	}

	// ---------------------------------------------------------------- potions

	/** "str", "spd", "heal" or null. Only splash potions. */
	private static String kind(ItemStack st) {
		if (st.isEmpty() || !st.is(Items.SPLASH_POTION)) return null;
		PotionContents pc = st.get(DataComponents.POTION_CONTENTS);
		if (pc == null) return null;
		for (MobEffectInstance e : pc.getAllEffects()) {
			String n = e.getEffect().getRegisteredName();
			if (n.contains("strength")) return "str";
			if (n.contains("speed")) return "spd";
			if (n.contains("instant_health") || n.contains("healing")) return "heal";
		}
		return null;
	}

	private static int hotbarKind(LocalPlayer p, String k) {
		for (int i = 0; i < 9; i++) {
			if (k.equals(kind(p.getInventory().getItem(i)))) return i;
		}
		return -1;
	}

	// ---- refill: inventory -> empty hotbar slots, spread over 3 ticks ----

	private static List<int[]> refillLeft = null; // {menuSlot, hotbarIndex}
	private static int refillPerTick = 1;
	private static int refillTotal = 0;

	private static void startRefill(Minecraft mc) {
		LocalPlayer p = mc.player;
		List<Integer> empties = new ArrayList<>();
		for (int i = 0; i < 9; i++) {
			if (p.getInventory().getItem(i).isEmpty()) empties.add(i);
		}
		if (empties.isEmpty()) {
			msg(mc, "Хотбар полон: нет пустых слотов");
			return;
		}
		int str = -1, spd = -1;
		List<Integer> heals = new ArrayList<>();
		for (int i = 9; i < 36; i++) {
			String k = kind(p.getInventory().getItem(i));
			if (k == null) continue;
			if (k.equals("str") && str < 0) str = i;
			else if (k.equals("spd") && spd < 0) spd = i;
			else if (k.equals("heal")) heals.add(i);
		}
		List<int[]> plan = new ArrayList<>();
		int e = 0;
		// exactly one strength and one speed potion in the hotbar
		if (hotbarKind(p, "str") < 0 && str >= 0 && e < empties.size()) plan.add(new int[] {str, empties.get(e++)});
		if (hotbarKind(p, "spd") < 0 && spd >= 0 && e < empties.size()) plan.add(new int[] {spd, empties.get(e++)});
		// instant health in every other empty slot
		for (int h : heals) {
			if (e >= empties.size()) break;
			plan.add(new int[] {h, empties.get(e++)});
		}
		if (plan.isEmpty()) {
			msg(mc, "В инвентаре нет подходящих взрывных зелий");
			return;
		}
		refillLeft = plan;
		refillTotal = plan.size();
		refillPerTick = (plan.size() + 2) / 3; // done in 3 ticks
	}

	private static boolean refillTick(Minecraft mc) {
		LocalPlayer p = mc.player;
		for (int n = 0; n < refillPerTick && !refillLeft.isEmpty(); n++) {
			int[] a = refillLeft.remove(0);
			// menu slot of an inventory index 9..35 is the index itself; SWAP puts it into the hotbar slot
			mc.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, a[0], a[1], ClickType.SWAP, p);
		}
		if (refillLeft.isEmpty()) {
			refillLeft = null;
			msg(mc, "Зелья пополнены: " + refillTotal);
		}
		return true;
	}

	// ---- throw strength + speed under our feet ----

	private static void throwPotions(Minecraft mc) {
		LocalPlayer p = mc.player;
		int str = hotbarKind(p, "str");
		int spd = hotbarKind(p, "spd");
		if (str < 0 || spd < 0) {
			msg(mc, "Нужны взрывные зелья силы и скорости в хотбаре");
			return;
		}
		int prevSlot = p.getInventory().getSelectedSlot();
		float prevPitch = p.getXRot();
		p.setXRot(90.0f); // straight down: the potions break under the feet
		p.getInventory().setSelectedSlot(str);
		mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
		p.getInventory().setSelectedSlot(spd);
		mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
		// the aim and the item go back to where they were
		p.setXRot(prevPitch);
		p.getInventory().setSelectedSlot(prevSlot);
		p.swing(InteractionHand.MAIN_HAND);
	}

	// ---------------------------------------------------------------- crystal

	private static int crystalStep = -1; // -1 idle, 0 = place crystal next, 1 = wait for the crystal and hit it
	private static int crystalTimer = 0;
	private static int crystalHits = 0;
	private static int crystalPrevSlot = 0;
	private static BlockPos crystalBase = null;

	private static void startCrystal(Minecraft mc) {
		LocalPlayer p = mc.player;
		int obs = hotbarSlot(p, Items.OBSIDIAN);
		int cry = hotbarSlot(p, Items.END_CRYSTAL);
		if (obs < 0 || cry < 0) {
			msg(mc, "Нужны обсидиан и кристалл в хотбаре");
			return;
		}
		if (!(mc.hitResult instanceof BlockHitResult bhr) || mc.hitResult.getType() != HitResult.Type.BLOCK) {
			msg(mc, "Наведи прицел на блок");
			return;
		}
		BlockPos hit = bhr.getBlockPos();
		boolean alreadyBase = mc.level.getBlockState(hit).is(Blocks.OBSIDIAN) || mc.level.getBlockState(hit).is(Blocks.BEDROCK);
		crystalPrevSlot = p.getInventory().getSelectedSlot();
		BlockPos base;
		if (alreadyBase) {
			base = hit;
		} else {
			base = hit.relative(bhr.getDirection());
			if (!mc.level.getBlockState(base).canBeReplaced()) {
				msg(mc, "Сюда обсидиан не поставить");
				return;
			}
		}
		if (!mc.level.getBlockState(base.above()).isAir()) {
			msg(mc, "Над обсидианом нет места для кристалла");
			return;
		}
		// a block can be placed from 4.5 blocks, but a crystal can be hit only from ~3: otherwise it would just stand there
		AABB future = new AABB(base.getX() - 0.5, base.getY() + 1.0, base.getZ() - 0.5, base.getX() + 1.5, base.getY() + 3.0, base.getZ() + 1.5);
		double lim = p.entityInteractionRange() - 0.2;
		if (future.distanceToSqr(p.getEyePosition()) > lim * lim) {
			msg(mc, "Подойди ближе: кристалл не достать");
			return;
		}
		crystalBase = base;
		if (!alreadyBase) {
			p.getInventory().setSelectedSlot(obs);
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, bhr);
			p.swing(InteractionHand.MAIN_HAND);
		}
		crystalStep = 0;
		crystalTimer = 0;
		crystalHits = 0;
	}

	private static boolean crystalTick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (crystalBase == null) {
			crystalStep = -1;
			return false;
		}
		crystalTimer++;
		if (crystalStep == 0) {
			if (crystalTimer < 1) return true; // one tick: the obsidian is placed first
			int cry = hotbarSlot(p, Items.END_CRYSTAL);
			if (cry < 0) {
				finishCrystal(p);
				return false;
			}
			p.getInventory().setSelectedSlot(cry);
			BlockHitResult top = new BlockHitResult(Vec3.atCenterOf(crystalBase).add(0.0, 0.5, 0.0), Direction.UP, crystalBase, false);
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, top);
			p.swing(InteractionHand.MAIN_HAND);
			crystalStep = 1;
			crystalTimer = 0;
			return true;
		}
		// step 1: the crystal has to appear on our side, then hit it (again, if it is still there)
		AABB box = new AABB(crystalBase.above()).inflate(0.3);
		List<EndCrystal> list = mc.level.getEntitiesOfClass(EndCrystal.class, box);
		if (!list.isEmpty()) {
			if (crystalHits >= 4) {
				finishCrystal(p);
				return false;
			}
			if (crystalHits == 0 || crystalTimer >= 2) {
				mc.gameMode.attack(p, list.get(0));
				p.swing(InteractionHand.MAIN_HAND);
				crystalHits++;
				crystalTimer = 0;
			}
			return true;
		}
		if (crystalHits > 0) { // it exploded
			finishCrystal(p);
			return false;
		}
		if (crystalTimer > 20) {
			finishCrystal(p);
			return false;
		}
		return true;
	}

	private static void finishCrystal(LocalPlayer p) {
		p.getInventory().setSelectedSlot(crystalPrevSlot);
		crystalStep = -1;
		crystalBase = null;
	}
}
