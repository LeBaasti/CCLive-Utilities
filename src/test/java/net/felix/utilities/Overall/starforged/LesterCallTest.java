package net.felix.utilities.Overall.starforged;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LesterCallTest {

	@Test
	void onlyStarforgeableCraftsAtMaxLevelCount() {
		assertTrue(LesterCallCounter.qualifies(80.0, 100));
		assertTrue(LesterCallCounter.qualifies(95.5, 120));
		assertFalse(LesterCallCounter.qualifies(79.9, 100));
		assertFalse(LesterCallCounter.qualifies(90.0, 99));
		assertFalse(LesterCallCounter.qualifies(null, 100));
		assertFalse(LesterCallCounter.qualifies(90.0, null));
	}

	@Test
	void addsAndReachesThreshold() {
		assertEquals(10, LesterCallCounter.add(0, 10));
		assertEquals(5, LesterCallCounter.add(-3, 5));
		assertEquals(Integer.MAX_VALUE, LesterCallCounter.add(Integer.MAX_VALUE, 10));
		assertFalse(LesterCallCounter.reached(999, 1000));
		assertTrue(LesterCallCounter.reached(LesterCallCounter.add(995, 10), 1000));
	}

	@Test
	void randomThresholdStaysInRange() {
		java.util.Random random = new java.util.Random(42L);
		int min = Integer.MAX_VALUE;
		int max = Integer.MIN_VALUE;
		for (int i = 0; i < 10_000; i++) {
			int threshold = LesterCallCounter.randomThreshold(random);
			assertTrue(LesterCallCounter.isValidThreshold(threshold));
			min = Math.min(min, threshold);
			max = Math.max(max, threshold);
		}
		assertEquals(900, min);
		assertEquals(1300, max);
		assertFalse(LesterCallCounter.isValidThreshold(899));
		assertFalse(LesterCallCounter.isValidThreshold(1301));
	}

	@Test
	void parsesItemScore() {
		assertEquals(82.5, LesterCallCounter.parseScore("82.5"));
		assertEquals(82.5, LesterCallCounter.parseScore(" 82,5 "));
		assertNull(LesterCallCounter.parseScore("NaN"));
		assertNull(LesterCallCounter.parseScore(""));
		assertNull(LesterCallCounter.parseScore("abc"));
		assertNull(LesterCallCounter.parseScore(null));
	}

	@Test
	void ringsBeforeAccept() {
		assertTrue(LesterCallOverlay.isRinging(500f));
		assertFalse(LesterCallOverlay.isRinging(1500f));
		assertFalse(LesterCallOverlay.isRinging(LesterCallOverlay.ACCEPT));
	}

	@Test
	void everyVariantIsConsistent() {
		assertTrue(LesterCallVariant.ALL.size() >= 2);
		for (LesterCallVariant v : LesterCallVariant.ALL) {
			String id = v.id();
			assertEquals(v, LesterCallVariant.byId(id));
			assertEquals(v.lines().length, v.lineStarts().length, id);
			assertEquals(v.lines().length, v.lineEnds().length, id);
			for (int i = 0; i < v.lineStarts().length; i++) {
				assertTrue(v.lineEnds()[i] > v.lineStarts()[i], id);
				if (i + 1 < v.lineStarts().length) {
					assertTrue(v.lineEnds()[i] <= v.lineStarts()[i + 1], id);
				}
			}
			float previousEnd = 0f;
			for (float[] part : v.speech()) {
				assertTrue(part[0] >= previousEnd && part[1] > part[0], id);
				previousEnd = part[1];
			}
			assertTrue(previousEnd < v.callMs(), id);
			assertEquals(-1, v.lineAt(-1f), id);
			assertEquals(0, v.lineAt(v.lineStarts()[0]), id);
			assertEquals(v.lines().length - 1, v.lineAt(v.callMs() - 1f), id);
			assertEquals(-1, v.lineAt(v.callMs()), id);
			assertTrue(v.isTalking(v.speech()[0][0]), id);
		}
		assertNull(LesterCallVariant.byId("unknown"));
		assertEquals(0f, LesterCallVariant.CLASSIC.baitMs());
		assertEquals(1000f, LesterCallVariant.BAIT.baitMs());
		assertFalse(LesterCallVariant.CLASSIC.isTalking(1400f));
	}
}
