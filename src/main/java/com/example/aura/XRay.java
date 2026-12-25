package com.example.aura;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Finds the selected ores around the player; ArmorHud draws their outlines over the screen. */
public final class XRay {

	public static final String[] NAMES = {"Уголь", "Железо", "Медь", "Золото", "Редстоун", "Лазурит",
			"Алмазы", "Изумруды", "Кварц", "Древние обломки"};
	private static final int[] COLORS = {0xFF808080, 0xFFD8AF93, 0xFFE77C56, 0xFFFFD700, 0xFFFF2020,
			0xFF2850FF, 0xFF4EFFF0, 0xFF17DD62, 0xFFFFFFFF, 0xFFB0603A};

	public static boolean enabled = false;
	public static final boolean[] selected = {false, false, false, false, false, false, true, false, false, true};

	private static final int CHUNKS = 12;
	private static final int PER_TICK = 8; // chunks scanned per tick, so the game does not freeze
	private static final int LIMIT = 400;

	public record Ore(BlockPos pos, int color) {
	}

	public static List<Ore> found = List.of();
	private static final Map<Long, List<Ore>> byChunk = new HashMap<>();
	private static final ArrayDeque<int[]> queue = new ArrayDeque<>();
	private static Object world = null;
	private static int timer = 0;

	private XRay() {
	}

	/** Called after a change in the menu: scan again from the start. */
	public static void rescan() {
		byChunk.clear();
		queue.clear();
		found = List.of();
		timer = 0;
	}

	public static void tick(Minecraft mc) {
		if (!enabled || mc.player == null || mc.level == null) {
			if (world != null) rescan();
			world = null;
			return;
		}
		if (world != mc.level) {
			rescan();
			world = mc.level;
		}
		int cx = mc.player.chunkPosition().x;
		int cz = mc.player.chunkPosition().z;
		if (queue.isEmpty()) fillQueue(cx, cz);
		for (int i = 0; i < PER_TICK && !queue.isEmpty(); i++) {
			int[] c = queue.poll();
			scanChunk(mc, c[0], c[1]);
		}
		if (timer-- > 0) return;
		timer = 10;
		BlockPos me = mc.player.blockPosition();
		List<Ore> list = new ArrayList<>();
		for (List<Ore> l : byChunk.values()) list.addAll(l);
		list.sort(Comparator.comparingDouble(o -> o.pos().distSqr(me)));
		found = list.size() > LIMIT ? new ArrayList<>(list.subList(0, LIMIT)) : list;
	}

	/** Nearest chunks first; results for chunks that are now too far are dropped. */
	private static void fillQueue(int cx, int cz) {
		byChunk.keySet().removeIf(k -> Math.abs((int) (k >> 32) - cx) > CHUNKS
				|| Math.abs((int) k.longValue() - cz) > CHUNKS);
		List<int[]> all = new ArrayList<>();
		for (int x = -CHUNKS; x <= CHUNKS; x++) {
			for (int z = -CHUNKS; z <= CHUNKS; z++) all.add(new int[] {cx + x, cz + z});
		}
		all.sort(Comparator.comparingInt(c -> (c[0] - cx) * (c[0] - cx) + (c[1] - cz) * (c[1] - cz)));
		queue.addAll(all);
	}

	private static void scanChunk(Minecraft mc, int cx, int cz) {
		long key = ((long) cx << 32) | (cz & 0xFFFFFFFFL);
		LevelChunk chunk = mc.level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
		if (chunk == null) {
			byChunk.remove(key); // not sent by the server
			return;
		}
		List<Ore> list = new ArrayList<>();
		LevelChunkSection[] sections = chunk.getSections();
		for (int i = 0; i < sections.length; i++) {
			LevelChunkSection sec = sections[i];
			// quick check: skip sections without any selected ore
			if (sec.hasOnlyAir() || !sec.maybeHas(st -> wanted(st))) continue;
			int baseY = mc.level.getSectionYFromSectionIndex(i) * 16;
			for (int x = 0; x < 16; x++) {
				for (int y = 0; y < 16; y++) {
					for (int z = 0; z < 16; z++) {
						int type = type(sec.getBlockState(x, y, z));
						if (type >= 0 && selected[type]) {
							list.add(new Ore(new BlockPos(cx * 16 + x, baseY + y, cz * 16 + z), COLORS[type]));
						}
					}
				}
			}
		}
		byChunk.put(key, list);
	}

	private static boolean wanted(BlockState s) {
		int t = type(s);
		return t >= 0 && selected[t];
	}

	private static int type(BlockState s) {
		if (s.isAir()) return -1;
		if (s.is(BlockTags.COAL_ORES)) return 0;
		if (s.is(BlockTags.IRON_ORES)) return 1;
		if (s.is(BlockTags.COPPER_ORES)) return 2;
		if (s.is(BlockTags.GOLD_ORES)) return 3;
		if (s.is(BlockTags.REDSTONE_ORES)) return 4;
		if (s.is(BlockTags.LAPIS_ORES)) return 5;
		if (s.is(BlockTags.DIAMOND_ORES)) return 6;
		if (s.is(BlockTags.EMERALD_ORES)) return 7;
		if (s.is(Blocks.NETHER_QUARTZ_ORE)) return 8;
		if (s.is(Blocks.ANCIENT_DEBRIS)) return 9;
		return -1;
	}
}
