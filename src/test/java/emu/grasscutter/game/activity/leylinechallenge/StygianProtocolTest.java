package emu.grasscutter.game.activity.leylinechallenge;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.CodedInputStream;
import com.google.protobuf.CodedOutputStream;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.HDHLLCCCLJMOuterClass.HDHLLCCCLJM;
import emu.grasscutter.net.proto.JJKBEPPIFIEOuterClass.JJKBEPPIFIE;
import emu.grasscutter.net.proto.MKADIBABGKHOuterClass.MKADIBABGKH;
import emu.grasscutter.net.proto.LeyLineChallengeDetailInfo._LeyLineChallengeDetailInfo;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class StygianProtocolTest {
    private static byte[] encodeTeam(boolean trial, int... avatars) throws IOException {
        var teamBytes = new ByteArrayOutputStream();
        var team = CodedOutputStream.newInstance(teamBytes);
        for (int id : avatars) {
            var avatarBytes = new ByteArrayOutputStream();
            var avatar = CodedOutputStream.newInstance(avatarBytes);
            if (trial) avatar.writeBool(5, true); // is_trial_avatar = 5
            avatar.writeUInt32(10, id); // avatar_id = 10
            avatar.flush();
            team.writeByteArray(6, avatarBytes.toByteArray()); // avatar_list = 6
        }
        team.flush();
        return teamBytes.toByteArray();
    }

    private static byte[] roundRequest(int round, boolean trial, int... avatars)
            throws IOException {
        var bytes = new ByteArrayOutputStream();
        var out = CodedOutputStream.newInstance(bytes);
        out.writeByteArray(12, encodeTeam(trial, avatars)); // EIODHKFEMGO = 12
        out.writeUInt32(13, round); // KDBLHFFGAJL = 13
        out.flush();
        return bytes.toByteArray();
    }

    @Test
    void verifiesAll72StygianAndMatchOpcodes() {
        assertEquals(20391, PacketOpcodes.LeyLineChallengeEnterReq);
        assertEquals(26534, PacketOpcodes.LeyLineChallengeEnterRsp);
        assertEquals(27097, PacketOpcodes.LeyLineChallengeSetTeamReq);
        assertEquals(1139, PacketOpcodes.LeyLineChallengeSetTeamRsp);
        assertEquals(21181, PacketOpcodes.LeyLineChallengeSetRoundTeamReq);
        assertEquals(25464, PacketOpcodes.LeyLineChallengeSetRoundTeamRsp);
        assertEquals(26138, PacketOpcodes.LeyLineChallengeStartReq);
        assertEquals(3376, PacketOpcodes.LeyLineChallengeStartRsp);
        assertEquals(6042, PacketOpcodes.LeyLineChallengeRetryReq);
        assertEquals(29973, PacketOpcodes.LeyLineChallengeRetryRsp);
        assertEquals(158, PacketOpcodes.LeyLineChallengeTerminateReq);
        assertEquals(26896, PacketOpcodes.LeyLineChallengeTerminateRsp);
        assertEquals(21710, PacketOpcodes.LeyLineChallengeStageNotify);
        assertEquals(26544, PacketOpcodes.LeyLineChallengeSettleNotify);
        assertEquals(4986, PacketOpcodes.LeyLineChallengeGetDataReq);
        assertEquals(21538, PacketOpcodes.LeyLineChallengeGetDataRsp);
        assertEquals(21625, PacketOpcodes._GalleryInitNotify);
        assertEquals(7446, PacketOpcodes.SceneGalleryInfoNotify);
        assertEquals(21594, PacketOpcodes.GalleryStartNotify);
        assertEquals(20042, PacketOpcodes.GalleryStopNotify);
        assertEquals(29016, PacketOpcodes.GetAllSceneGalleryInfoRsp);
        assertEquals(20106, PacketOpcodes.PlayerStartMatchReq);
        assertEquals(21663, PacketOpcodes.PlayerStartMatchRsp);
        assertEquals(29576, PacketOpcodes.PlayerMatchInfoNotify);
        assertEquals(20579, PacketOpcodes.PlayerMatchSuccNotify);
        assertEquals(5621, PacketOpcodes.PlayerMatchStopNotify);
        assertEquals(2937, PacketOpcodes.PlayerCancelMatchReq);
        assertEquals(28081, PacketOpcodes.PlayerCancelMatchRsp);
        assertEquals(8928, PacketOpcodes.PlayerConfirmMatchReq);
        assertEquals(26126, PacketOpcodes.PlayerConfirmMatchRsp);
        assertEquals(3994, PacketOpcodes.PlayerGuestConfirmMatchReq);
        assertEquals(20355, PacketOpcodes.PlayerGuestConfirmMatchRsp);
        assertEquals(23917, PacketOpcodes.PlayerMatchAgreedResultNotify);
    }

    @Test
    void roundRequestParsesExplicitAndHighDifficultyRoundOnlyPayloads() throws IOException {
        var request = StygianRoundRequest.parse(roundRequest(2, false, 10000007, 10000021));
        assertEquals(2, request.round());
        assertTrue(request.hasTeam());
        assertEquals(List.of(10000007, 10000021), request.avatars());

        // Official 7.2 high-difficulty payload omits team (field 12): EEEEIMKFKCL=1 (0x28 0x01), round=2 (0x68 0x02).
        var highDiff = StygianRoundRequest.parse(new byte[] {0x28, 1, 0x68, 2});
        assertEquals(2, highDiff.round());
        assertFalse(highDiff.hasTeam());
        assertTrue(highDiff.avatars().isEmpty());

        assertThrows(IOException.class, () -> StygianRoundRequest.parse(roundRequest(0, false, 1)));
        assertThrows(IOException.class, () -> StygianRoundRequest.parse(roundRequest(4, false, 1)));
        assertThrows(
                IOException.class, () -> StygianRoundRequest.parse(roundRequest(1, false, 1, 1)));
        assertThrows(IOException.class, () -> StygianRoundRequest.parse(roundRequest(1, true, 1)));
        assertThrows(
                IOException.class,
                () -> StygianRoundRequest.parse(roundRequest(1, false, 1, 2, 3, 4, 5)));
    }

    @Test
    void teamListParsesEnterAndSetTeamPayloads() throws IOException {
        var bytes = new ByteArrayOutputStream();
        var out = CodedOutputStream.newInstance(bytes);
        out.writeUInt32(4, 5); // difficulty = 4
        out.writeByteArray(13, encodeTeam(false, 10000071, 10000089));
        out.writeByteArray(13, encodeTeam(false, 10000046));
        out.writeByteArray(13, encodeTeam(false));
        out.flush();

        var teams = StygianProtocol.parseTeamList(bytes.toByteArray(), 13);
        assertEquals(3, teams.size());
        assertEquals(List.of(10000071, 10000089), teams.get(0));
        assertEquals(List.of(10000046), teams.get(1));
        assertEquals(List.of(), teams.get(2));
    }

    @Test
    void stageAndSettlePacketsUse72WireTags() throws IOException {
        var records =
                List.of(
                        new StygianNativeState.RoundRecord(25, true, 1, 123, List.of(10000007)),
                        new StygianNativeState.RoundRecord(0, false, 2, 123, List.of(10000021)));
        var galleryInfo = StygianGalleryPackets.info(83302, 123, 1, 2, 5, 185);
        var stage =
                StygianNativeState.packet(
                        "tx-1", 123, 5, 2, true, 42L, galleryInfo, List.of(), records);
        assertEquals(21710, stage.getOpcode());

        var in = CodedInputStream.newInstance(stage.getData());
        int stageVal = 0, difficulty = 0, owner = 0, round = 0;
        var encodedRecords = new ArrayList<byte[]>();
        for (int tag; (tag = in.readTag()) != 0; ) {
            switch (tag >>> 3) {
                case 4 -> stageVal = in.readUInt32();
                case 10 -> encodedRecords.add(in.readByteArray());
                case 12 -> difficulty = in.readUInt32();
                case 13 -> owner = in.readUInt32();
                case 14 -> round = in.readUInt32();
                default -> in.skipField(tag);
            }
        }
        assertEquals(2, stageVal);
        assertEquals(5, difficulty);
        assertEquals(123, owner);
        assertEquals(2, round);
        assertEquals(2, encodedRecords.size());

        var first = StygianProtocol.fields(encodedRecords.get(0));
        var second = StygianProtocol.fields(encodedRecords.get(1));
        assertEquals(1, first.get(1)); // is_finished = 1
        assertEquals(25, first.get(3)); // cost_time = 3
        assertEquals(1, first.get(15)); // KDBLHFFGAJL = 15
        assertEquals(2, second.get(15));

        var settle =
                StygianNativeState.settle(
                        5, 1, true, true, records.get(0), records, List.of(10000007));
        assertEquals(26544, settle.getOpcode());
        var settleFields = StygianProtocol.fields(settle.getData());
        assertEquals(1, settleFields.get(1)); // _cur_round_num
        assertEquals(1, settleFields.get(3)); // is_new_record
        assertEquals(1, settleFields.get(5)); // is_succ
        assertEquals(5, settleFields.get(12)); // difficulty
    }

    @Test
    void galleryPacketsAndDetailInfoUse72WireTags() throws IOException {
        var init = StygianGalleryPackets.init(83302);
        assertEquals(21625, init.getOpcode());
        assertEquals(83302, StygianProtocol.fields(init.getData()).get(5));

        var start = StygianGalleryPackets.start(83302, 123, 1, 10, 190);
        assertEquals(21594, start.getOpcode());
        var sf = StygianProtocol.fields(start.getData());
        assertEquals(123, sf.get(3));
        assertEquals(83302, sf.get(4));
        assertEquals(190, sf.get(10));
        assertEquals(10, sf.get(12));
        assertEquals(1, sf.get(14));

        var stop = StygianGalleryPackets.stop(83302, 9);
        assertEquals(20042, stop.getOpcode());
        var stf = StygianProtocol.fields(stop.getData());
        assertEquals(83302, stf.get(9));
        assertEquals(9, stf.get(14));

        var notify = StygianGalleryPackets.notify(83302, 123, 1, 2, 10, 190);
        assertEquals(7446, notify.getOpcode());

        // Verify generated _LeyLineChallengeDetailInfo uses exact 7.2 wire tags (not 20000+ placeholders).
        var detail =
                _LeyLineChallengeDetailInfo.newBuilder()
                        .setIDIHOMKNMHE(HDHLLCCCLJM.newBuilder().setScheduleId(5269013))
                        .addDifficultyInfoList(MKADIBABGKH.newBuilder().setDifficulty(3))
                        .setLEEHFFLICIK(1797991199L)
                        .setLBCGNOOJDIC(true)
                        .setALJFGLAPKKM(
                                JJKBEPPIFIE.newBuilder()
                                        .setKOMPLLJLEOL(true)
                                        .setFIDIFABIGBH(5269013))
                        .build();
        var seenTags = new ArrayList<Integer>();
        var din = CodedInputStream.newInstance(detail.toByteArray());
        for (int tag; (tag = din.readTag()) != 0; ) {
            seenTags.add(tag >>> 3);
            din.skipField(tag);
        }
        assertEquals(List.of(2, 3, 7, 9, 13), seenTags);
    }
}
