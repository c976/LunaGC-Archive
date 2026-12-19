package emu.grasscutter.game.home;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerPathfindingEnterSceneReq;
import emu.grasscutter.server.packet.recv.HandlerToTheMoonEnterSceneReq;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

final class HomeNavigationHandshakeTest {
    @Test
    void pathfindingAndMoonRepliesEchoTheirOwnRequestSequence() throws Exception {
        var session = new RecordingSession();
        // Native PacketHead.client_sequence_id is field 3.
        new HandlerPathfindingEnterSceneReq()
                .handle(session, new byte[] {24, 17}, new byte[] {96, 3});
        new HandlerToTheMoonEnterSceneReq()
                .handle(session, new byte[] {24, 18}, new byte[] {32, 3});
        assertEquals(
                List.of(
                        PacketOpcodes.PathfindingEnterSceneRsp,
                        PacketOpcodes.ToTheMoonEnterSceneRsp),
                session.packets.stream().map(BasePacket::getOpcode).toList());
        assertEquals(
                17, PacketHead.parseFrom(session.packets.get(0).getHeader()).getClientSequenceId());
        assertEquals(
                18, PacketHead.parseFrom(session.packets.get(1).getHeader()).getClientSequenceId());
        session.packets.forEach(packet -> assertArrayEquals(new byte[0], packet.getData()));
    }

    private static final class RecordingSession extends GameSession {
        final List<BasePacket> packets = new ArrayList<>();

        RecordingSession() {
            super(null);
        }

        @Override
        public void send(BasePacket packet) {
            packets.add(packet);
        }
    }
}
