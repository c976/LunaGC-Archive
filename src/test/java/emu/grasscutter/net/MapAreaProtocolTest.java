package emu.grasscutter.net;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.MapAreaChangeNotifyOuterClass.MapAreaChangeNotify;
import emu.grasscutter.server.packet.send.PacketMapAreaChangeNotify;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import org.junit.jupiter.api.Test;

final class MapAreaProtocolTest {
    @Test
    void changeNotifyUsesSevenTwoLayout() {
        var packet = new PacketMapAreaChangeNotify(56, true);
        assertEquals(PacketOpcodes.MapAreaChangeNotify, packet.getOpcode());
        // map_area_info_list on field 12 holding {map_area_id 56, is_open true}.
        assertEquals("720408381001", HexFormat.of().formatHex(packet.getData()));
    }

    @Test
    void changeNotifyEncodesMultipleMapAreaStates() throws Exception {
        var states = new LinkedHashMap<Integer, Boolean>();
        states.put(18, false);
        states.put(56, true);
        var packet = new PacketMapAreaChangeNotify(states);
        var notify = MapAreaChangeNotify.parseFrom(packet.getData());
        assertEquals(2, notify.getMapAreaInfoListCount());
        assertEquals(18, notify.getMapAreaInfoList(0).getMapAreaId());
        assertFalse(notify.getMapAreaInfoList(0).getIsOpen());
        assertEquals(56, notify.getMapAreaInfoList(1).getMapAreaId());
        assertTrue(notify.getMapAreaInfoList(1).getIsOpen());
    }
}
