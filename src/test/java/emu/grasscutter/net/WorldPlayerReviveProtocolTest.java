package emu.grasscutter.net;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.managers.stamina.StaminaManager;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.EnterReason;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.game.world.World;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.PlayerEnterSceneNotifyOuterClass.PlayerEnterSceneNotify;
import emu.grasscutter.net.proto.SceneEntityDrownReqOuterClass.SceneEntityDrownReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerSceneEntityDrownReq;
import emu.grasscutter.server.packet.recv.HandlerWorldPlayerReviveReq;
import emu.grasscutter.server.packet.send.PacketEnterScenePeerNotify;
import emu.grasscutter.server.packet.send.PacketPlayerEnterSceneNotify;
import emu.grasscutter.server.packet.send.PacketWorldPlayerReviveRsp;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Verified 7.2 bindings for world revival and entity drowning (#287). */
final class WorldPlayerReviveProtocolTest {
    @Test
    void reviveAndDrownHandlersBindVerifiedSevenTwoOpcodes() {
        var reviveAnno = HandlerWorldPlayerReviveReq.class.getAnnotation(Opcodes.class);
        assertNotNull(reviveAnno);
        assertEquals(21369, reviveAnno.value());

        var drownAnno = HandlerSceneEntityDrownReq.class.getAnnotation(Opcodes.class);
        assertNotNull(drownAnno);
        assertEquals(1724, drownAnno.value());
    }

    @Test
    void sceneEntityDrownReqUsesFieldFour() throws Exception {
        // Field 4 varint 33554433 (0x02000001): tag (4<<3)|0 = 0x20.
        var req = SceneEntityDrownReq.parseFrom(HexFormat.of().parseHex("2081808010"));
        assertEquals(0x02000001, req.getEntityId());
    }

    @Test
    void reviveHandlerRunsRealRespawnTeamAndSendsRevivalSceneTransition() throws Exception {
        List<BasePacket> sessionPackets = new ArrayList<>();

        var player = new TestPlayers.TestPlayer(TestPlayers.server(), 991287);
        Field staminaField = Player.class.getDeclaredField("staminaManager");
        staminaField.setAccessible(true);
        staminaField.set(player, new StaminaManager(player));
        player.setSceneId(3);
        player.setWorld(new World(player));

        var session =
                new GameSession(null) {
                    @Override
                    public Player getPlayer() {
                        return player;
                    }

                    @Override
                    public void send(BasePacket packet) {
                        sessionPackets.add(packet);
                    }
                };

        new HandlerWorldPlayerReviveReq().handle(session, new byte[0], new byte[0]);

        var enterScene =
                player.sent.stream()
                        .filter(PacketPlayerEnterSceneNotify.class::isInstance)
                        .findFirst()
                        .orElseThrow();
        var notify = PlayerEnterSceneNotify.parseFrom(enterScene.getData());
        assertEquals((3 - 49379) ^ 11523, notify.getSceneId());
        assertEquals(
                (EnterReason.Revival.getValue() ^ 43962) + 40350, notify.getEnterReason());
        assertTrue(player.sent.stream().anyMatch(PacketEnterScenePeerNotify.class::isInstance));
        assertEquals(1, sessionPackets.size());
        assertInstanceOf(PacketWorldPlayerReviveRsp.class, sessionPackets.getFirst());
        assertEquals(PacketOpcodes.WorldPlayerReviveRsp, sessionPackets.getFirst().getOpcode());
    }
}
