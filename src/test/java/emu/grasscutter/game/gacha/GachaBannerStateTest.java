package emu.grasscutter.game.gacha;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

class GachaBannerStateTest {
    private static final Gson GSON = new Gson();

    @Test
    void rotatingOutAChartedItemClearsItsFatePointsAndKeepsSharedPity() {
        var banner =
                GSON.fromJson(
                        """
                        {"bannerType":"WEAPON","rateUpItems5":[11501,11502]}
                        """,
                        GachaBanner.class);
        var progress = new PlayerGachaBannerInfo();
        progress.setPity5(35);
        progress.setWishItemId(11507);
        progress.setFailedChosenItemPulls(1);

        assertEquals(0, banner.reconcileEpitomizedPath(progress));
        assertEquals(0, progress.getWishItemId());
        assertEquals(0, progress.getFailedChosenItemPulls());
        assertEquals(35, progress.getPity5());

        progress.setWishItemId(11502);
        progress.setFailedChosenItemPulls(1);
        assertEquals(11502, banner.reconcileEpitomizedPath(progress));
        assertEquals(1, progress.getFailedChosenItemPulls());
    }

    @Test
    void eventWishActionsFollowTheSameWindowAsBannerVisibility() {
        var event =
                GSON.fromJson(
                        """
                        {"bannerType":"CHARACTER","beginTime":100,"endTime":200}
                        """,
                        GachaBanner.class);
        assertFalse(event.isActiveAt(99));
        assertTrue(event.isActiveAt(100));
        assertTrue(event.isActiveAt(200));
        assertFalse(event.isActiveAt(201));

        var permanent =
                GSON.fromJson(
                        """
                        {"bannerType":"STANDARD","beginTime":100,"endTime":200}
                        """,
                        GachaBanner.class);
        assertTrue(permanent.isActiveAt(99));
        assertTrue(permanent.isActiveAt(201));
    }
}
