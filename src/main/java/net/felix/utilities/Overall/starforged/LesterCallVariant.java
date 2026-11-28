package net.felix.utilities.Overall.starforged;

import java.util.List;

/**
 * One version of the Lester call: subtitles, their timing in the recording and an optional bait before the phone
 * rings. All times are ms from the moment the call is accepted ({@link LesterCallOverlay#ACCEPT}), except
 * {@link #baitMs}. The voice is the sound event {@code cclive-utilities:<sound>}; without it only subtitles show.
 *
 * @param id         name used by the test command
 * @param sound      sound event path, e.g. "lester_call" for {@code sounds/lester_call.ogg}
 * @param lines      subtitle lines
 * @param lineStarts start of each line
 * @param lineEnds   end of the last spoken part of each line (the subtitle is fully typed then)
 * @param speech     spoken parts (start, end), drive the voice wave on the phone
 * @param callMs     call length from accept to hang up
 * @param baitMs     how long the fake Sternengeschmiedet animation plays before the phone appears, 0 for none
 */
record LesterCallVariant(String id, String sound, String[] lines, float[] lineStarts, float[] lineEnds,
		float[][] speech, float callMs, float baitMs) {

	/** Lester removed the stars. Timings measured from sounds/lester_call.ogg (17.06 s). */
	static final LesterCallVariant CLASSIC = new LesterCallVariant("classic", "lester_call",
			new String[] {
					"Hey, it's Lester.",
					"A thousand crafts and not a single star? That's not bad luck, buddy.",
					"I hacked into the smithing system for a sec and removed your stars.",
					"Wasn't a problem at all. I'm just good at this stuff.",
					"Don't call me. I'll call you." },
			new float[] { 110f, 1620f, 6670f, 10750f, 14300f },
			new float[] { 1144f, 6324f, 10339f, 13650f, 16706f },
			new float[][] { { 110f, 1144f }, { 1618f, 4373f }, { 4820f, 6324f }, { 6667f, 10339f },
					{ 10750f, 12028f }, { 12376f, 13650f }, { 14296f, 15311f }, { 15600f, 16706f } },
			17100f, 0f);

	/**
	 * One second of the real Sternengeschmiedet animation, then Lester calls and laughs at the player.
	 * Timings are placeholders until sounds/lester_call_bait.ogg is recorded; adjust them to the recording.
	 */
	static final LesterCallVariant BAIT = new LesterCallVariant("bait", "lester_call_bait",
			new String[] {
					"Hahahaha!",
					"Oh man, you should've seen your face.",
					"You really thought you got Sternengeschmiedet, huh?",
					"Nope. Still no star. I removed it, remember?",
					"Keep crafting, buddy. Lester out." },
			new float[] { 100f, 2000f, 4300f, 7500f, 11000f },
			new float[] { 1800f, 4000f, 7100f, 10600f, 13200f },
			new float[][] { { 100f, 1800f }, { 2000f, 4000f }, { 4300f, 7100f }, { 7500f, 10600f },
					{ 11000f, 13200f } },
			13700f, 1000f);

	static final List<LesterCallVariant> ALL = List.of(CLASSIC, BAIT);

	static LesterCallVariant byId(String id) {
		for (LesterCallVariant variant : ALL) {
			if (variant.id.equals(id)) {
				return variant;
			}
		}
		return null;
	}

	/** Time from start of the phone animation to hang up. */
	float callEnd() {
		return LesterCallOverlay.ACCEPT + callMs;
	}

	/** Index of the subtitle line shown at call time t (from accept), or -1. */
	int lineAt(float inCall) {
		if (inCall < 0f || inCall >= callMs) {
			return -1;
		}
		int index = -1;
		for (int i = 0; i < lineStarts.length; i++) {
			if (inCall >= lineStarts[i]) {
				index = i;
			}
		}
		return index;
	}

	/** True while a spoken part plays at call time t (from accept). */
	boolean isTalking(float inCall) {
		for (float[] part : speech) {
			if (inCall >= part[0] && inCall < part[1]) {
				return true;
			}
		}
		return false;
	}
}
