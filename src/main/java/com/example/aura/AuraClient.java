package com.example.aura;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class AuraClient implements ClientModInitializer {

	// ---- settings (toggled in the menu) ----
	/** KillAura + AutoAim are ONE feature. */
	public static boolean killAura = false;
	/** Teleport around the nearest player and attack (see Ranch.java). */
	public static boolean ranch = false;
	/** Hold W -> run after the target (plain vanilla movement, no velocity tricks). */
	public static boolean chase = true;
	public static boolean highlight = true;
	public static boolean autoAxe = true;
	/** Trigger bot: hits whatever player is under the crosshair as soon as the cooldown is full. */
	public static boolean triggerBot = false;
	/** HP bar above every other player. */
	public static boolean hpBars = true;
	/** Radar with the players around you. */
	public static boolean radar = true;
	/** List of enabled modules on the screen. */
	public static boolean moduleList = true;
	/** FPS / ping / coordinates in the corner. */
	public static boolean infoHud = true;
	/** Combo counter under the crosshair. */
	public static boolean comboHud = true;
	/** Purple particle trail behind the player. */
	public static boolean trail = true;
	/** Target info (name + health) on the screen while the aura has a target. */
	public static boolean targetHud = true;
	/** Particles on the target when we hit it. */
	public static boolean hitFx = true;
	/** Night vision (client side): the world is bright everywhere. */
	public static boolean nightVision = false;
	/** Hit and run: a quick step back after every sword hit (gets us out of the enemy reach). */
	public static boolean backstep = false;
	/** Eats a golden apple from the hotbar when health is low. */
	public static boolean autoGapple = true;
	/** Anti-miss: a click that misses still hits an enemy that is in reach in front of you. */
	public static boolean antiMiss = true;
	/** Auto-totem: a Totem of Undying goes to the offhand when health is low. */
	public static boolean autoTotem = true;
	/** Experimental: hit WITHOUT lowering the shield (shield never has to be raised again after a hit). */
	public static boolean shieldWhileHit = false;
	/** Armor durability next to the hotbar. */
	public static boolean armorHud = true;
	/** Other players get a 5x wider hitbox for the crosshair (client side). */
	public static boolean bigHitbox = false;
	/** Margin added on every side of other players hitboxes for the crosshair (blocks). Player width is 0.6. */
	public static float hitboxMargin = 2.0f;
	public static boolean autoShield = true;
	/** Smaller, horizontal sword with a horizontal swing animation (first person). */
	public static boolean swordTweak = true;
	/** Visual effects (client-side particles). */
	public static boolean wings = true;
	/** 0 = night (black/purple), 1 = demon (bat), 2 = angel (white). */
	public static int wingStyle = 0;
	/** Real (renderer) fog, not particles. */
	public static boolean fog = true;
	/** Shooting stars (particles). */
	public static boolean stars = true;
	/** Purple sky, moon instead of sun, big stars, no clouds (environment attributes). */
	public static boolean nightSky = true;
	/** Shield and screen fire sit lower so they do not cover the view. */
	public static boolean handsTweak = true;
	public static double range = 4.2;
	/** How far away we look for a target to aim at / chase. */
	public static double followRange = 8.0;

	private static KeyMapping menuKey;
	private static KeyMapping toggleKey;
	private static AbstractClientPlayer target;
	private static boolean shieldHeld = false;
	private static int shieldHold = 0;
	private static int pulseTick = 0;
	// zig-zag chase
	private static int critWait = 0;
	private static boolean nvApplied = false;
	private static int backTicks = 0;
	private static int eatCooldown = 0;
	private static int eatTicks = -1;
	private static int eatReturn = -1;
	private static int axeCd = 0;
	private static int axeTries = 0;
	private static boolean prevAttackDown = false;
	private static boolean prevPvpKey = false;
	private static final Map<UUID, Vec3> velMap = new HashMap<>();
	private static int totemCooldown = 0;
	private static int zigDir = 1;
	private static int zigTicks = 0;
	private static boolean zigApplied = false;
	// previous positions of other players (to predict where they will be)
	private static final Map<UUID, Vec3> prevPos = new HashMap<>();

	// screen shake control: view bobbing is switched off while the aura is active
	private static Boolean savedBob = null;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("auramod", "main"));
		menuKey = KeyBindingHelper.registerKeyBinding(
				new KeyMapping("key.auramod.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, category));
		toggleKey = KeyBindingHelper.registerKeyBinding(
				new KeyMapping("key.auramod.toggle", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, category));

		Tools.load();
		ClientTickEvents.START_CLIENT_TICK.register(this::antiMissTick);
		ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("auramod", "visuals"),
				(graphics, tickCounter) -> Visuals.render(graphics, tickCounter.getGameTimeDeltaPartialTick(false)));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("auramod", "wings"),
				(graphics, tickCounter) -> ArmorHud.renderWings(graphics, tickCounter.getGameTimeDeltaPartialTick(false)));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("auramod", "xray"),
				(graphics, tickCounter) -> ArmorHud.renderXray(graphics, tickCounter.getGameTimeDeltaPartialTick(false)));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("auramod", "radar"),
				(graphics, tickCounter) -> ArmorHud.renderRadar(graphics, tickCounter.getGameTimeDeltaPartialTick(false)));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("auramod", "info_hud"),
				(graphics, tickCounter) -> ArmorHud.renderInfo(graphics));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("auramod", "combo_hud"),
				(graphics, tickCounter) -> ArmorHud.renderCombo(graphics));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("auramod", "module_list"),
				(graphics, tickCounter) -> ArmorHud.renderModules(graphics));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("auramod", "target_hud"),
				(graphics, tickCounter) -> ArmorHud.renderTarget(graphics, ranch ? Ranch.target() : killAura ? target : null));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("auramod", "armor_hud"),
				(graphics, tickCounter) -> ArmorHud.render(graphics));
	}

	private void onTick(Minecraft mc) {
		VisualFx.tick(mc);
		XRay.tick(mc);
		Clicker.tick(mc);
		boolean pvpDown = mc.player != null && mc.screen == null && Tools.down(Tools.pvpKey);
		if (pvpDown && !prevPvpKey) {
			ranch = !ranch;
			if (ranch) {
				autoTotem = true;
				autoGapple = true;
			}
			mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(
					ranch ? "PvP режим включён" : "PvP режим выключен"), true);
		}
		prevPvpKey = pvpDown;

		while (menuKey.consumeClick()) {
			if (mc.screen == null) {
				mc.setScreen(new AuraScreen());
			}
		}

		// R = toggle KillAura (with auto-aim)
		while (toggleKey.consumeClick()) {
			killAura = !killAura;
			if (mc.player != null) {
				mc.player.displayClientMessage(
						Component.literal("Килаура + автонаводка + щит: " + (killAura ? "ВКЛ" : "ВЫКЛ")), true);
			}
		}

		if (mc.player == null || mc.level == null || mc.gameMode == null) {
			target = null;
			ranch = false;
			Ranch.reset();
			setNoBob(mc, false);
			stopShield(mc);
			return;
		}
		if (Tools.tick(mc)) return; // crystal / potion sequences own the player for a few ticks
		autoTotem(mc);
		updateNightVision(mc);
		if (autoEat(mc)) return; // eating takes all our attention (and the aura pauses)
		if (AutoMace.tick(mc)) {
			axeAbort(mc);
			releaseZig(mc);
			stopShield(mc);
			return;
		}
		if (triggerBot && !killAura && mc.screen == null && !mc.player.isUsingItem()
				&& mc.hitResult instanceof EntityHitResult ehr
				&& ehr.getEntity() instanceof AbstractClientPlayer tp && tp != mc.player
				&& mc.player.getAttackStrengthScale(0.5f) >= 1.0f
				&& hitDist(mc.player, tp) <= reach(mc.player)) {
			mc.gameMode.attack(mc.player, tp);
			mc.player.swing(InteractionHand.MAIN_HAND);
			VisualFx.hit(mc.level, tp);
		}

		// Ranch replaces the normal movement and attack of the aura
		if (!ranch) Ranch.reset();
		if (ranch && mc.screen == null) {
			axeAbort(mc);
			releaseZig(mc);
			target = null;
			setNoBob(mc, false);
			shieldHold = 0;
			stopShield(mc);
			Ranch.tick(mc);
			return;
		}

		if (!killAura || mc.screen != null) {
			axeAbort(mc);
			releaseZig(mc);
			target = null;
			setNoBob(mc, false);
			shieldHold = 0;
			stopShield(mc);
			return;
		}

		LocalPlayer p = mc.player;

		// no view bobbing while the aura works -> no screen shake from walking / circling
		setNoBob(mc, true);

		target = findTarget(mc);

		// shield in the left hand: raised BEFORE a hit can land (enemy in reach and looking at us),
		// held a few ticks, then lowered again when there is no threat.
		// It is also dropped a few ticks BEFORE our own swing: a raised shield makes our hits not land.
		boolean shieldOn = shieldWanted(threatNear(mc));
		// drop the shield one tick before our own swing, but only if that swing is really coming
		boolean axeWork = target != null && autoAxe && enemyShielding(target) && hitDist(p, target) <= reach(p) && hasAxe(p);
		boolean swingSoon = !shieldWhileHit && target != null
				&& (axeWork || (hitDist(p, target) <= reach(p) && stillInReach(p, target)
				&& p.getAttackStrengthScale(0.5f) >= 0.95f));
		updateShield(mc, shieldOn && !swingSoon);

		if (target == null) {
			releaseZig(mc);
			return;
		}

		// 1) auto-aim (smooth, with a dead zone, so the camera does not jerk)
		aimAt(p, target);

		// 2) shield break: the target blocks -> swap to the axe, hit at once, swap back (same tick)
		boolean inReach = hitDist(p, target) <= reach(p) && stillInReach(p, target);
		if (axeCd > 0) axeCd--;
		boolean enemyShield = enemyShielding(target);
		if (!enemyShield) axeTries = 0;
		// shield break uses only the plain distance (no prediction): speed matters more than precision here
		boolean blocking = autoAxe && enemyShield && hitDist(p, target) <= reach(p) && hasAxe(p);
		boolean axeBusy = axeStage != 0;
		if (axeBusy) {
			axeStageTick(mc);
		} else if (blocking) {
			// never hit a raised shield with the sword. Axe: at once when the shield goes up, once more when it
			// really blocks, and after that only with a full charge (a weak axe hit may not disable the shield)
			boolean charged = p.getAttackStrengthScale(0.5f) >= 0.95f;
			boolean free = axeTries == 0 || (axeTries == 1 && target.isBlocking());
			if (axeCd <= 0 && (free || charged) && axeStart(mc)) {
				axeTries++;
			}
		} else if (inReach && p.getAttackStrengthScale(0.5f) >= 1.0f) {
			// 3) sword hit. With Space held every hit must be a CRIT: we hit only while falling
			//    (and not sprinting); if that does not happen within ~15 ticks, hit anyway.
			boolean critMode = mc.options.keyJump.isDown() && !p.isInWater() && !p.onClimbable();
			boolean falling = !p.onGround() && p.getDeltaMovement().y < -0.05 && p.fallDistance > 0.0; // really falling
			// the hit packet is handled by the server a moment later: do not hit if we land in the next ~2 ticks
			double dy = Math.min(-0.1, p.getDeltaMovement().y * 2.0);
			boolean landsSoon = falling && !mc.level.noCollision(p, p.getBoundingBox().move(0.0, dy, 0.0));
			boolean critNow = falling && !landsSoon;
			if (!critMode || critNow || ++critWait > 12) {
				critWait = 0;
				// a raised shield (item in use) stops our own hits from landing: lower it for this swing
				if (p.isUsingItem() && !shieldWhileHit) {
					mc.gameMode.releaseUsingItem(p);
				}
				// a crit needs "not sprinting" ON THE SERVER: tell it right now, before the hit packet
				if (critMode && p.isSprinting()) {
					p.setSprinting(false);
					if (mc.getConnection() != null) {
						mc.getConnection().send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(p,
								net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
					}
				}
				mc.gameMode.attack(p, target);
				p.swing(InteractionHand.MAIN_HAND);
				VisualFx.hit(mc.level, target);
				// (the shield goes up again on the NEXT tick: attack + block in one tick looks like a cheat to servers)
				if (backstep) backTicks = 3;
			}
		}

		// hit and run: for 3 ticks after a hit we are pushed away from the target
		if (backTicks > 0) {
			backTicks--;
			Vec3 away = p.position().subtract(target.position());
			double len = Math.sqrt(away.x * away.x + away.z * away.z);
			if (len > 1.0E-4) {
				Vec3 m = p.getDeltaMovement();
				p.setDeltaMovement(m.x + away.x / len * 0.25, m.y, m.z + away.z / len * 0.25);
			}
		}

		// 4) hold W -> chase. We already look at the target, so W runs towards it; while the target is
		//    still out of reach we alternate A / D every few ticks: left, right, left ... until we are there.
		if (chase && mc.options.keyUp.isDown()) {
			boolean critMove = mc.options.keyJump.isDown() && hitDist(p, target) < reach(p) + 3.0;
			if (critMove) {
				p.setSprinting(false);
			} else if (!p.isUsingItem() && !p.horizontalCollision && p.getFoodData().getFoodLevel() > 6) {
				p.setSprinting(true);
			}
			zigzag(mc, hitDist(p, target) > reach(p));
		} else {
			releaseZig(mc);
		}
	}

	private void zigzag(Minecraft mc, boolean active) {
		if (!active) {
			releaseZig(mc);
			return;
		}
		if (--zigTicks <= 0) {
			zigDir = -zigDir;
			zigTicks = 7 + mc.player.getRandom().nextInt(6);
		}
		mc.options.keyLeft.setDown(zigDir < 0);
		mc.options.keyRight.setDown(zigDir > 0);
		zigApplied = true;
	}

	private void releaseZig(Minecraft mc) {
		if (zigApplied) {
			mc.options.keyLeft.setDown(false);
			mc.options.keyRight.setDown(false);
			zigApplied = false;
		}
	}

	/**
	 * Auto-totem. Health below 6 (3 hearts): swap a Totem of Undying from the inventory into the offhand.
	 * Health >= 12 (6 hearts): swap the shield back (when auto-shield is on). It cannot make anybody unkillable:
	 * a totem saves from death once and is used up.
	 */
	private void autoTotem(Minecraft mc) {
		if (!autoTotem || mc.screen != null) return;
		LocalPlayer p = mc.player;
		if (totemCooldown > 0) {
			totemCooldown--;
			return;
		}
		boolean totemInHand = p.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
		float hp = p.getHealth();
		if (hp < 6.0f && !totemInHand) {
			if (swapToOffhand(mc, Items.TOTEM_OF_UNDYING)) totemCooldown = 20;
		} else if (autoShield && hp >= 18.0f && totemInHand) {
			// the totem stays in the hand until we are almost fully healed (no endless swapping)
			if (swapToOffhand(mc, Items.SHIELD)) totemCooldown = 40;
		} else if (autoShield && hp >= 10.0f && p.getOffhandItem().isEmpty()) {
			// the totem popped and the hand is empty: the shield comes back
			if (swapToOffhand(mc, Items.SHIELD)) totemCooldown = 40;
		}
	}

	/**
	 * Auto-gapple: health <= 8 (4 hearts) and a golden apple in the hotbar -> select it, hold use until it
	 * is eaten, then go back to the previous slot. Returns true while eating.
	 */
	private boolean autoEat(Minecraft mc) {
		if (!autoGapple) return false;
		LocalPlayer p = mc.player;
		if (eatTicks < 0) {
			if (eatCooldown > 0) {
				eatCooldown--; // after a golden apple we wait 15 seconds (300 ticks) before the next one
				return false;
			}
			if (mc.screen != null || p.getHealth() > 8.0f) return false;
			// critical HP: the totem goes to the left hand first, the apple waits
			if (autoTotem && p.getHealth() < 6.0f && !p.getOffhandItem().is(Items.TOTEM_OF_UNDYING) && hasItem(p, Items.TOTEM_OF_UNDYING)) return false;
			int slot = -1;
			for (int i = 0; i < 9; i++) {
				var st = p.getInventory().getItem(i);
				if (st.is(Items.GOLDEN_APPLE) || st.is(Items.ENCHANTED_GOLDEN_APPLE)) {
					slot = i;
					break;
				}
			}
			if (slot < 0) return false;
			eatReturn = p.getInventory().getSelectedSlot();
			p.getInventory().setSelectedSlot(slot);
			stopShield(mc);
			eatTicks = 0;
		}
		eatTicks++;
		// the apple is eaten ONLY from the main hand (the left hand stays for the totem / shield)
		if (!p.getMainHandItem().is(Items.GOLDEN_APPLE) && !p.getMainHandItem().is(Items.ENCHANTED_GOLDEN_APPLE)) {
			mc.options.keyUse.setDown(false);
			if (eatReturn >= 0) p.getInventory().setSelectedSlot(eatReturn);
			eatReturn = -1;
			eatTicks = -1;
			return false;
		}
		mc.options.keyUse.setDown(true);
		if (eatTicks == 1 && !p.isUsingItem()) {
			mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
		}
		boolean finished = eatTicks > 5 && !p.isUsingItem();
		if (finished || eatTicks > 50 || mc.screen != null) {
			mc.options.keyUse.setDown(false);
			if (eatReturn >= 0) p.getInventory().setSelectedSlot(eatReturn);
			eatReturn = -1;
			eatTicks = -1;
			eatCooldown = 300;
			return false;
		}
		return true;
	}

	private static LocalPlayer p0(Minecraft mc) {
		return mc.player;
	}

	/** Night vision is only an effect shown on our side: the server does not know about it. */
	private void updateNightVision(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (nightVision) {
			if (!p.hasEffect(MobEffects.NIGHT_VISION)) {
				p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 1000, 0, false, false, false));
			}
			nvApplied = true;
		} else if (nvApplied) {
			p.removeEffect(MobEffects.NIGHT_VISION);
			nvApplied = false;
		}
	}

	private boolean swapToOffhand(Minecraft mc, net.minecraft.world.item.Item item) {
		LocalPlayer p = mc.player;
		for (int i = 0; i < 36; i++) {
			if (p.getInventory().getItem(i).is(item)) {
				int slot = i < 9 ? 36 + i : i; // hotbar slots are 36..44 in the inventory menu
				mc.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, slot, 40, ClickType.SWAP, p);
				return true;
			}
		}
		return false;
	}

	/**
	 * Where will we both be when the hit packet arrives (~2 ticks)? Hits that would arrive too late
	 * (the enemy runs away) are rejected by the server and look like misses, so we do not send them.
	 */
	private static boolean stillInReach(LocalPlayer p, AbstractClientPlayer t) {
		Vec3 tv = velMap.getOrDefault(t.getUUID(), Vec3.ZERO);
		Vec3 mv = p.getDeltaMovement();
		Vec3 eye = p.getEyePosition().add(mv.x * 2.0, 0.0, mv.z * 2.0);
		double d = Math.sqrt(t.getBoundingBox().move(tv.x * 2.0, 0.0, tv.z * 2.0).distanceToSqr(eye));
		return d <= reach(p);
	}

	/** Anti-miss for manual clicks: a click that hit nothing still hits an enemy in reach in front of us. */
	private void antiMissTick(Minecraft mc) {
		boolean down = mc.options.keyAttack.isDown();
		boolean pressed = down && !prevAttackDown;
		prevAttackDown = down;
		if (!antiMiss || !pressed || mc.screen != null) return;
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null || mc.gameMode == null || p.isSpectator()) return;
		if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY) return; // vanilla hits it
		AbstractClientPlayer best = null;
		double bestDist = Double.MAX_VALUE;
		Vec3 look = p.getViewVector(1.0f);
		for (AbstractClientPlayer o : mc.level.players()) {
			if (o == p || !o.isAlive() || o.isSpectator()) continue;
			double d = hitDist(p, o);
			if (d > reach(p)) continue;
			Vec3 to = o.getBoundingBox().getCenter().subtract(p.getEyePosition());
			if (to.lengthSqr() < 1.0E-6 || look.dot(to.normalize()) < 0.35) continue; // roughly in front
			if (d < bestDist) {
				bestDist = d;
				best = o;
			}
		}
		if (best != null) {
			mc.gameMode.attack(p, best);
			p.swing(InteractionHand.MAIN_HAND);
		}
	}

	/** Distance from our eyes to the closest point of the target's hitbox - this is what the server checks. */
	private static double hitDist(LocalPlayer p, AbstractClientPlayer t) {
		return Math.sqrt(t.getBoundingBox().distanceToSqr(p.getEyePosition()));
	}

	/** Our reach: the menu value, but never more than the server accepts (otherwise hits are silently dropped). */
	private static double reach(LocalPlayer p) {
		// in the air (jumping) the enemy position we see lags behind the server one: keep a bigger safety margin
		return Math.min(range, p.entityInteractionRange() - 0.1);
	}

	private void setNoBob(Minecraft mc, boolean active) {
		if (active) {
			if (savedBob == null) {
				savedBob = mc.options.bobView().get();
				mc.options.bobView().set(false);
			}
		} else if (savedBob != null) {
			mc.options.bobView().set(savedBob);
			savedBob = null;
		}
	}

	/**
	 * True if a hit may land within a fraction of a second: an enemy is close, or will be within
	 * reach in about 6 ticks at its current speed, and is not turned away from us. The shield needs
	 * ~5 ticks to become effective, so it has to go up BEFORE the hit.
	 */
	private boolean threatNear(Minecraft mc) {
		LocalPlayer p = mc.player;
		boolean threat = false;
		for (AbstractClientPlayer o : mc.level.players()) {
			if (o == p) continue;
			Vec3 now = o.position();
			Vec3 prev = prevPos.put(o.getUUID(), now); // always keep the history up to date
			if (!o.isAlive() || o.isSpectator()) continue;
			double d = p.distanceTo(o);
			if (d > 10.0) continue;
			Vec3 vel = prev == null ? Vec3.ZERO : now.subtract(prev);
			velMap.put(o.getUUID(), vel);
			Vec3 toMe = p.getEyePosition().subtract(o.getEyePosition());
			if (toMe.lengthSqr() < 1.0E-6) return true;
			double facing = o.getViewVector(1.0f).dot(toMe.normalize());
			double future = p.position().distanceTo(now.add(vel.scale(6.0)));
			if (facing > -0.3 && (d <= 9.0 || future <= 5.0)) threat = true;
			// the enemy is swinging right now: keep the shield up for the whole swing
			if (o.swinging && d <= 6.0) threat = true;
		}
		return threat;
	}

	/**
	 * Should the shield be up this tick? Pulses: up 16 ticks (0.8 s), down 1 tick, repeated only while a
	 * threat exists. A shield only blocks 5 ticks after it goes up, so a short "up" would protect nothing.
	 */
	private boolean shieldWanted(boolean threat) {
		if (threat) {
			shieldHold = 6;
		} else if (shieldHold > 0) {
			shieldHold--;
		}
		// held without gaps: every re-raise costs 5 ticks in which the shield blocks nothing
		return shieldHold > 0;
	}

	private void updateShield(Minecraft mc, boolean enemyClose) {
		LocalPlayer p = mc.player;
		boolean want = autoShield && enemyClose && p.getOffhandItem().is(Items.SHIELD);
		if (want) {
			mc.options.keyUse.setDown(true);
			shieldHeld = true;
			// raise it directly (do not wait for the vanilla key handling): left hand
			if (!p.isUsingItem() && mc.gameMode != null) {
				mc.gameMode.useItem(p, InteractionHand.OFF_HAND);
			}
		} else {
			stopShield(mc);
		}
	}

	private void stopShield(Minecraft mc) {
		if (shieldHeld) {
			mc.options.keyUse.setDown(false);
			shieldHeld = false;
			LocalPlayer p = mc.player;
			// lower it right now: the "down" tick of the pulse must really happen
			if (p != null && mc.gameMode != null && p.isUsingItem() && p.getUseItem().is(Items.SHIELD)) {
				mc.gameMode.releaseUsingItem(p);
			}
		}
	}

	private void aimAt(LocalPlayer p, AbstractClientPlayer t) {
		Vec3 eye = p.getEyePosition();
		Vec3 to = t.getBoundingBox().getCenter();
		double dx = to.x - eye.x;
		double dy = to.y - eye.y;
		double dz = to.z - eye.z;
		double flat = Math.sqrt(dx * dx + dz * dz);

		float wantYaw = (float) (Mth.atan2(dz, dx) * 180.0 / Math.PI) - 90.0f;
		float wantPitch = (float) -(Mth.atan2(dy, flat) * 180.0 / Math.PI);

		float yawDiff = Mth.wrapDegrees(wantYaw - p.getYRot());
		float pitchDiff = wantPitch - p.getXRot();

		// dead zone: tiny errors are ignored, so the camera does not twitch
		// in the air (jumping) the eye height keeps changing: aim slower and almost ignore small pitch errors,
		// otherwise the camera shakes up and down
		boolean air = !p.onGround();
		float closeFactor = flat < 2.0 ? 0.5f : 1.0f;
		float yawStep = Math.abs(yawDiff) < 0.6f ? 0.0f
				: Mth.clamp(yawDiff * (air ? 0.25f : 0.35f) * closeFactor, -20.0f, 20.0f);
		float pitchStep = Math.abs(pitchDiff) < (air ? 5.0f : 1.0f) ? 0.0f
				: Mth.clamp(pitchDiff * (air ? 0.08f : 0.3f) * closeFactor, -10.0f, 10.0f);

		p.setYRot(p.getYRot() + yawStep);
		p.setXRot(Mth.clamp(p.getXRot() + pitchStep, -90.0f, 90.0f));
	}

	/** The enemy is raising / holding a shield (no waiting for the 5-tick block delay). */
	private static boolean enemyShielding(AbstractClientPlayer t) {
		if (!t.isUsingItem()) return false;
		return t.getUseItem().is(Items.SHIELD) || t.getOffhandItem().is(Items.SHIELD) && t.getUsedItemHand() == InteractionHand.OFF_HAND
				|| t.getMainHandItem().is(Items.SHIELD) && t.getUsedItemHand() == InteractionHand.MAIN_HAND;
	}

	private static boolean hasItem(LocalPlayer p, net.minecraft.world.item.Item item) {
		for (int i = 0; i < 36; i++) {
			if (p.getInventory().getItem(i).is(item)) return true;
		}
		return false;
	}

	private static boolean hasAxe(LocalPlayer p) {
		for (int i = 0; i < 9; i++) {
			if (p.getInventory().getItem(i).is(ItemTags.AXES)) return true;
		}
		return false;
	}

	private static int axeStage = 0; // 0 idle, 1 axe in hand: hit now, 2 hit done: swap back
	private static int axePrevSlot = 0;

	/**
	 * Shield break in 3 short steps, one per tick (like a quick real player, servers cancel hits when slot swap and
	 * attack come in the same tick): tick 0 swap to the axe, tick 1 hit, tick 2 swap back.
	 */
	private boolean axeStart(Minecraft mc) {
		LocalPlayer p = mc.player;
		int axeSlot = -1;
		for (int i = 0; i < 9; i++) {
			if (p.getInventory().getItem(i).is(ItemTags.AXES)) {
				axeSlot = i;
				break;
			}
		}
		if (axeSlot == -1) return false;
		if (p.isUsingItem()) {
			mc.gameMode.releaseUsingItem(p);
		}
		axePrevSlot = p.getInventory().getSelectedSlot();
		p.getInventory().setSelectedSlot(axeSlot);
		axeStage = axePrevSlot == axeSlot ? 1 : 1;
		return true;
	}

	private void axeStageTick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (axeStage == 1) {
			if (target != null && hitDist(p, target) <= reach(p) + 0.4) {
				mc.gameMode.attack(p, target);
				p.swing(InteractionHand.MAIN_HAND);
				VisualFx.hit(mc.level, target);
			}
			axeStage = 2;
		} else {
			p.getInventory().setSelectedSlot(axePrevSlot);
			axeStage = 0;
			axeCd = 2;
		}
	}

	private void axeAbort(Minecraft mc) {
		if (axeStage != 0 && mc.player != null) {
			mc.player.getInventory().setSelectedSlot(axePrevSlot);
		}
		axeStage = 0;
	}

	private AbstractClientPlayer findTarget(Minecraft mc) {
		AbstractClientPlayer best = null;
		double bestDist = Double.MAX_VALUE;
		for (AbstractClientPlayer p : mc.level.players()) {
			if (p == mc.player || !p.isAlive() || p.isSpectator()) continue;
			double d = mc.player.distanceTo(p);
			if (d <= followRange && d < bestDist) {
				bestDist = d;
				best = p;
			}
		}
		return best;
	}
}
