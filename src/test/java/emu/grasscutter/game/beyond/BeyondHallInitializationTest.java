package emu.grasscutter.game.beyond;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.CodedInputStream;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.scene.BeyondHallData;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.BeyondHallAuthMode._BeyondHallAuthMode;
import emu.grasscutter.net.proto.LFPJDBOHNNFOuterClass.LFPJDBOHNNF;
import emu.grasscutter.server.packet.send.PacketBeyondHallDataNotify;
import emu.grasscutter.server.packet.send.PacketBeyondHallUnlockNotify;
import emu.grasscutter.utils.FileUtils;
import emu.grasscutter.utils.JsonUtils;
import java.util.HashMap;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class BeyondHallInitializationTest {
    @Test
    @Tag("integration") // Audits the external 7.2 resource pack, not the empty startup fixture.
    void baseTemplateChooserGetsItsOwnNativeUnlockListRatherThanOnlyArchiveMetadata()
            throws Exception {
        var halls = new HashMap<>(GameData.getBeyondHallDataMap());
        var scenes = new HashMap<>(GameData.getSceneDataMap());
        try {
            GameData.getBeyondHallDataMap().clear();
            GameData.getSceneDataMap().clear();
            for (var row :
                    JsonUtils.loadToList(
                            FileUtils.getExcelPath("BeyondHallExcelConfigData.json"),
                            BeyondHallData.class))
                GameData.getBeyondHallDataMap().put(row.getId(), row);
            for (var row :
                    JsonUtils.loadToList(
                            FileUtils.getExcelPath("SceneExcelConfigData.json"), SceneData.class))
                GameData.getSceneDataMap().put(row.getId(), row);
            var packet = new PacketBeyondHallUnlockNotify();
            assertEquals(26451, packet.getOpcode());
            var wire = CodedInputStream.newInstance(packet.getData());
            assertEquals(18, wire.readTag()); // CABLCBALLKD.BBBMGBABKKI, packed uint32 field 2.
            var ids = CodedInputStream.newInstance(wire.readByteArray());
            var actual = new java.util.ArrayList<Integer>();
            while (!ids.isAtEnd()) actual.add(ids.readUInt32());
            assertEquals(List.of(1, 2, 11, 12, 13, 14, 15, 16, 17, 18, 19), actual);
            assertTrue(wire.isAtEnd());
        } finally {
            GameData.getBeyondHallDataMap().clear();
            GameData.getBeyondHallDataMap().putAll(halls);
            GameData.getSceneDataMap().clear();
            GameData.getSceneDataMap().putAll(scenes);
        }
    }

    @Test
    void currentHallHasTheActualInstanceAndMembersAndPublicAccessWithoutAnInventedArchive()
            throws Exception {
        var player = new Player();
        player.setUid(1099);
        player.setSceneId(2811);
        var packet = new PacketBeyondHallDataNotify(player);
        assertEquals(20764, packet.getOpcode());
        var data = LFPJDBOHNNF.parseFrom(packet.getData()).getCNLCIBODPKN();
        assertEquals((1099L << 32) | 2811, data.getHallGuid());
        assertEquals(1099, data.getBHHLAKCIKDG());
        assertEquals("千星奇域公共大厅", data.getMHEHLOLFJMO().getPANIBIBDGAI());
        var hall = data.getIDBNNGJHNGL().getDMPKBFGCNAJ();
        assertEquals(List.of(1099), hall.getPlayerUidListList());
        assertEquals(
                _BeyondHallAuthMode.Value.HallAuthModeFreedom, hall.getCEBKMJFLDHD().getAuthMode());
        assertEquals(0, hall.getHPCIHIGCEBE());
        var wire = CodedInputStream.newInstance(packet.getData());
        assertEquals(26, wire.readTag()); // The current hall is field 3 of the native notification.
    }
}
