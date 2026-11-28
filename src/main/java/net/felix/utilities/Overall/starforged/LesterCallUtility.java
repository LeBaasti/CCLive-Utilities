package net.felix.utilities.Overall.starforged;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.felix.CCLiveUtilities;
import net.felix.CCLiveUtilitiesConfig;
import net.felix.Community.leaderboards.collectors.SmithSkillCollector;
import net.felix.Community.leaderboards.panel.SmithSkill;
import net.felix.utilities.Overall.itemviewer.data.ItemCatalog;
import net.felix.utilities.Overall.itemviewer.data.ItemData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fun easter egg: after a random 900..1300 ({@link LesterCallCounter}) crafts without "Sternengeschmiedet" (only crafts with
 * an item score that allows it, at smith level 100), Lester calls on a phone in the bottom right corner and
 * tells the player he removed the stars. Each call picks a random {@link LesterCallVariant}; the bait variant first
 * plays one second of the real Sternengeschmiedet animation. Open inventories stay open; input is blocked while the call runs,
 * Escape skips it.
 * <p>
 * Counter and threshold of the current round are saved per account in {@code config/cclive-utilities/lester-call.json}.
 * For the bait variant the chat is hidden from the triggering craft until the fake animation ends, so the real
 * smithing state in the chat does not give the joke away. The voice line is the sound
 * event of the variant (e.g. {@code sounds/lester_call.ogg}); without it only subtitles show.
 * Voice and ringtone follow the config volume {@code lesterCallVolume}.
 */
public final class LesterCallUtility {

	private static final Logger LOGGER = LoggerFactory.getLogger("cclive-utilities/lester-call");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	/** Wait after the last craft of a round, so a "Sternengeschmiedet" state message of that very craft can still cancel. */
	private static final long TRIGGER_DELAY_MS = 1500L;

	// Only touched on the client thread.
	private static final Map<String, Integer> counts = new LinkedHashMap<>();
	private static final Map<String, Integer> thresholds = new LinkedHashMap<>();
	private static boolean loaded = false;
	private static Integer lastSmithLevel;
	private static long pendingAtMs = -1L;
	// Chosen when the threshold is reached, so a bait can hide the chat before the state message shows.
	private static LesterCallVariant pendingVariant;
	private static long testAtMs = -1L;
	private static LesterCallVariant testVariant;
	// Bait phase: the fake Sternengeschmiedet animation runs until baitEndAtMs, then the phone of baitVariant starts.
	private static long baitEndAtMs = -1L;
	private static LesterCallVariant baitVariant;
	private static float lastElapsed = -1f;
	private static SoundInstance voice;
	private static boolean initialized = false;

	private LesterCallUtility() {
	}

	public static void initialize() {
		if (initialized) {
			return;
		}
		initialized = true;
		ClientTickEvents.END_CLIENT_TICK.register(LesterCallUtility::onClientTick);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("cclive-utilities", "lester_call"),
				LesterCallOverlay::renderHud);
		// The HUD lies under open screens, so the call is drawn again on top of each screen.
		ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) ->
				ScreenEvents.afterExtract(screen).register((s, g, mouseX, mouseY, delta) ->
						LesterCallOverlay.renderOverScreen(g)));
	}

	static boolean isEnabled() {
		return CCLiveUtilitiesConfig.HANDLER.instance().lesterCallAnimationEnabled
				&& CCLiveUtilitiesConfig.isModRuntimeEnabled();
	}

	static boolean isRunning() {
		return LesterCallOverlay.isRunning() || baitEndAtMs >= 0L;
	}

	/**
	 * Counts a craft chat line (client thread). {@code batchItemName} is the last shift-clicked blueprint, needed
	 * because the batch message has no item name.
	 */
	static void onCraftMessage(String line, String batchItemName) {
		if (!isEnabled()) {
			return;
		}
		int crafts = StarforgedCraftTracker.craftCount(line);
		if (crafts <= 0) {
			return;
		}
		String name = StarforgedCraftTracker.craftedName(line);
		if (name == null) {
			name = batchItemName;
		}
		Minecraft client = Minecraft.getInstance();
		if (!LesterCallCounter.qualifies(itemScore(name), smithLevel(client))) {
			return;
		}
		String account = account(client);
		if (account == null) {
			return;
		}
		ensureLoaded();
		int count = LesterCallCounter.add(counts.getOrDefault(account, 0), crafts);
		counts.put(account, count);
		save();
		if (LesterCallCounter.reached(count, threshold(account)) && pendingAtMs < 0L) {
			pendingVariant = randomVariant();
			pendingAtMs = System.currentTimeMillis() + TRIGGER_DELAY_MS;
		}
	}

	/** A craft got "Sternengeschmiedet": the counter starts over (client thread). */
	static void onStarforged() {
		pendingAtMs = -1L;
		pendingVariant = null;
		String account = account(Minecraft.getInstance());
		if (account == null) {
			return;
		}
		ensureLoaded();
		Integer previous = counts.get(account);
		if (previous == null || previous != 0) {
			startRound(account);
		}
	}

	/**
	 * True while the chat must stay hidden for a bait: from the triggering craft (or the delayed test) until the
	 * fake Sternengeschmiedet animation is cut off. Read by {@code LesterChatHideMixin} while the chat renders.
	 */
	public static boolean isChatHidden() {
		return baitEndAtMs >= 0L
				|| (pendingAtMs >= 0L && pendingVariant != null && pendingVariant.baitMs() > 0f)
				|| (testAtMs >= 0L && testVariant != null && testVariant.baitMs() > 0f);
	}

	/** Ids of all variants, for the test command. */
	public static List<String> variantIds() {
		List<String> ids = new ArrayList<>();
		for (LesterCallVariant variant : LesterCallVariant.ALL) {
			ids.add(variant.id());
		}
		return ids;
	}

	/**
	 * Plays the call regardless of the counter and the config toggle (for testing), after {@code delayMs} so an
	 * inventory can be opened first. {@code variantId} null picks a random variant; returns false if unknown.
	 */
	public static boolean playTest(String variantId, long delayMs) {
		LesterCallVariant variant = variantId == null ? randomVariant() : LesterCallVariant.byId(variantId);
		if (variant == null) {
			return false;
		}
		Minecraft client = Minecraft.getInstance();
		long at = System.currentTimeMillis() + Math.max(0L, delayMs);
		client.execute(() -> {
			testVariant = variant;
			testAtMs = at;
		});
		return true;
	}

	/** Short status line for the test command. */
	public static String statusText() {
		Minecraft client = Minecraft.getInstance();
		String account = account(client);
		ensureLoaded();
		int count = account == null ? 0 : counts.getOrDefault(account, 0);
		Integer level = smithLevel(client);
		String threshold = account == null ? "?" : String.valueOf(threshold(account));
		return "Crafts ohne Stern: " + count + "/" + threshold + ", Schmiedelevel: "
				+ (level == null ? "unbekannt" : level) + ", aktiv: " + (isEnabled() ? "ja" : "nein");
	}

	static void cancel() {
		testAtMs = -1L;
		baitEndAtMs = -1L;
		baitVariant = null;
		LesterCallOverlay.stop();
		stopVoice();
		lastElapsed = -1f;
	}

	private static LesterCallVariant randomVariant() {
		List<LesterCallVariant> all = LesterCallVariant.ALL;
		return all.get(ThreadLocalRandom.current().nextInt(all.size()));
	}

	private static void start(Minecraft client, LesterCallVariant variant) {
		if (client.player == null || isRunning() || StarforgedOverlay.isRunning()) {
			return;
		}
		if (variant.baitMs() > 0f) {
			// Fake Sternengeschmiedet first; it closes the inventory like the real one.
			StarforgedAnimationUtility.playBait();
			baitVariant = variant;
			baitEndAtMs = System.currentTimeMillis() + Math.round(variant.baitMs());
			return;
		}
		startPhone(variant);
	}

	/** Open inventories stay open: the call is drawn over them and clicks are blocked meanwhile. */
	private static void startPhone(LesterCallVariant variant) {
		LesterCallOverlay.start(variant);
		lastElapsed = -1f;
	}

	private static void onClientTick(Minecraft client) {
		if (testAtMs >= 0L && System.currentTimeMillis() >= testAtMs) {
			testAtMs = -1L;
			start(client, testVariant == null ? randomVariant() : testVariant);
		}
		if (baitEndAtMs >= 0L && System.currentTimeMillis() >= baitEndAtMs) {
			// The bait is cut off abruptly, then the phone rings.
			LesterCallVariant variant = baitVariant;
			baitEndAtMs = -1L;
			baitVariant = null;
			StarforgedAnimationUtility.stopBait();
			ui(client, SoundEvents.NOTE_BLOCK_BASS.value(), 0.8f, 0.9f);
			ui(client, SoundEvents.NOTE_BLOCK_BASS.value(), 0.5f, 0.9f);
			if (variant != null) {
				startPhone(variant);
			}
		}
		if (pendingAtMs >= 0L && System.currentTimeMillis() >= pendingAtMs && !StarforgedOverlay.isRunning()) {
			LesterCallVariant variant = pendingVariant == null ? randomVariant() : pendingVariant;
			pendingAtMs = -1L;
			pendingVariant = null;
			String account = account(client);
			if (account != null && isEnabled()) {
				startRound(account);
				start(client, variant);
			}
		}
		float t = LesterCallOverlay.elapsed();
		if (t < 0f) {
			if (lastElapsed >= 0f) {
				// Ran out on its own.
				stopVoice();
				lastElapsed = -1f;
			}
			return;
		}
		playSounds(client, lastElapsed, t);
		lastElapsed = t;
	}

	// ------------------------------------------------------------------ sounds

	private static void playSounds(Minecraft client, float prev, float now) {
		// Ringtone: a fast two-tone trill in each ring burst, one note every 100 ms.
		for (float[] burst : LesterCallOverlay.RING_BURSTS) {
			for (float at = burst[0]; at < burst[1]; at += 100f) {
				if (crossed(prev, now, at)) {
					int step = Math.round((at - burst[0]) / 100f);
					float pitch = step % 2 == 0 ? 1.5f : 1.19f;
					ui(client, SoundEvents.NOTE_BLOCK_BIT.value(), pitch, 0.55f);
				}
			}
		}
		if (crossed(prev, now, LesterCallOverlay.ACCEPT)) {
			ui(client, SoundEvents.UI_BUTTON_CLICK.value(), 1.4f, 0.6f);
			playVoice(client);
		}
		float callEnd = LesterCallOverlay.variant().callEnd();
		if (crossed(prev, now, callEnd)) {
			stopVoice();
			ui(client, SoundEvents.NOTE_BLOCK_BIT.value(), 1.0f, 0.5f);
		}
		if (crossed(prev, now, callEnd + 180f)) {
			ui(client, SoundEvents.NOTE_BLOCK_BIT.value(), 0.75f, 0.5f);
		}
	}

	private static boolean crossed(float prev, float now, float at) {
		return prev < at && now >= at;
	}

	/** Configured call volume, 0..1. */
	private static float volume() {
		return Math.max(0, Math.min(100, CCLiveUtilitiesConfig.HANDLER.instance().lesterCallVolume)) / 100f;
	}

	private static void ui(Minecraft client, SoundEvent sound, float pitch, float volume) {
		float scaled = volume * volume();
		if (scaled > 0f) {
			client.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, scaled));
		}
	}

	/** Plays the optional recording, if some resource (mod or resource pack) registers the sound event. */
	private static void playVoice(Minecraft client) {
		Identifier id = Identifier.fromNamespaceAndPath("cclive-utilities", LesterCallOverlay.variant().sound());
		float volume = volume();
		if (volume <= 0f || client.getSoundManager().getSoundEvent(id) == null) {
			return;
		}
		voice = SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(id), 1.0f, volume);
		client.getSoundManager().play(voice);
	}

	private static void stopVoice() {
		if (voice != null) {
			Minecraft.getInstance().getSoundManager().stop(voice);
			voice = null;
		}
	}

	// ------------------------------------------------------------------ lookups

	private static Double itemScore(String name) {
		if (name == null || name.isBlank()) {
			return null;
		}
		ItemData item = ItemCatalog.findItemByNameFuzzy(StarforgedCraftTracker.itemName(name));
		return item == null ? null : LesterCallCounter.parseScore(item.itemScore);
	}

	/** Smith level from the tab list; the last known value is kept while the widget is missing. */
	private static Integer smithLevel(Minecraft client) {
		SmithSkill.Stand stand = SmithSkill.read(SmithSkillCollector.tabLines(client));
		if (stand != null) {
			lastSmithLevel = stand.level();
		}
		return lastSmithLevel;
	}

	private static String account(Minecraft client) {
		return client == null || client.player == null ? null : client.player.getUUID().toString();
	}

	// ------------------------------------------------------------------ persistence

	/** Threshold of the account's current round; a missing or invalid one is rolled and saved. */
	private static int threshold(String account) {
		ensureLoaded();
		Integer threshold = thresholds.get(account);
		if (threshold == null || !LesterCallCounter.isValidThreshold(threshold)) {
			threshold = LesterCallCounter.randomThreshold(ThreadLocalRandom.current());
			thresholds.put(account, threshold);
			save();
		}
		return threshold;
	}

	/** Counter back to 0 with a new random threshold. */
	private static void startRound(String account) {
		counts.put(account, 0);
		thresholds.put(account, LesterCallCounter.randomThreshold(ThreadLocalRandom.current()));
		save();
	}

	private static Path file() {
		return CCLiveUtilities.getConfigDir().resolve("cclive-utilities").resolve("lester-call.json");
	}

	private static void ensureLoaded() {
		if (loaded) {
			return;
		}
		loaded = true;
		Path file = file();
		if (!Files.isRegularFile(file)) {
			return;
		}
		try {
			JsonObject root = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonObject.class);
			if (root == null) {
				return;
			}
			readInts(root, "crafts", counts);
			// Missing in files written before the random threshold; threshold() rolls one then.
			readInts(root, "thresholds", thresholds);
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("Could not read {}", file, e);
		}
	}

	private static void readInts(JsonObject root, String key, Map<String, Integer> target) {
		if (!root.has(key) || !root.get(key).isJsonObject()) {
			return;
		}
		for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject(key).entrySet()) {
			if (entry.getValue().isJsonPrimitive()) {
				target.put(entry.getKey(), Math.max(0, entry.getValue().getAsInt()));
			}
		}
	}

	private static void save() {
		Path file = file();
		JsonObject crafts = new JsonObject();
		counts.forEach(crafts::addProperty);
		JsonObject rounds = new JsonObject();
		thresholds.forEach(rounds::addProperty);
		JsonObject root = new JsonObject();
		root.add("crafts", crafts);
		root.add("thresholds", rounds);
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
		} catch (IOException e) {
			LOGGER.warn("Could not write {}", file, e);
		}
	}
}
