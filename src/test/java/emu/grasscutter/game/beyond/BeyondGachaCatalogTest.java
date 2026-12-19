package emu.grasscutter.game.beyond;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.CodedInputStream;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.net.proto.BeyondGachaBriefInfoNotify._BeyondGachaBriefInfoNotify;
import emu.grasscutter.server.packet.send.PacketBeyondGachaBriefInfoNotify;
import java.util.HashSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class BeyondGachaCatalogTest {
    @Test
    @Tag("integration") // Audits the external 7.2 resource pack, not the empty startup fixture.
    void everyBannerUsesARealPreviewAndBothCategoriesHaveTheirResourceTicket() throws Exception {
        var info = BeyondGachaCatalog.info();
        assertEquals(0, info.getRetcode());
        assertEquals(19, info.getBeyondGachaInfoListCount());
        var schedules = new HashSet<Integer>();
        for (var banner : info.getBeyondGachaInfoListList()) {
            assertTrue(schedules.add(banner.getScheduleId()));
            assertEquals(banner.getScheduleId(), banner.getNPGMIFEJBGC());
            assertTrue(banner.getBeginTime() < System.currentTimeMillis() / 1000);
            assertTrue(banner.getEndTime() > System.currentTimeMillis() / 1000);
            if (banner.getScheduleId() == 1) {
                assertEquals(1000, banner.getBeyondGachaType());
                assertEquals(233, banner.getCostItemId());
            } else {
                assertTrue(banner.getScheduleId() >= 101 && banner.getScheduleId() <= 118);
                assertEquals(2000, banner.getBeyondGachaType());
                assertEquals(234, banner.getCostItemId());
            }
            // NPGMIFEJBGC's native reader branch is tag 13528 (field 1691, varint).
            var wire = CodedInputStream.newInstance(banner.toByteArray());
            boolean found = false;
            for (int tag; (tag = wire.readTag()) != 0; ) {
                if (tag == 13528) {
                    assertEquals(banner.getScheduleId(), wire.readUInt32());
                    found = true;
                } else wire.skipField(tag);
            }
            assertTrue(found);
        }
        var brief = new PacketBeyondGachaBriefInfoNotify();
        assertEquals(8149, brief.getOpcode());
        var previews = _BeyondGachaBriefInfoNotify.parseFrom(brief.getData());
        assertEquals(
                schedules,
                previews.getBriefInfoListList().stream()
                        .map(p -> p.getScheduleId())
                        .collect(java.util.stream.Collectors.toSet()));
    }
}
