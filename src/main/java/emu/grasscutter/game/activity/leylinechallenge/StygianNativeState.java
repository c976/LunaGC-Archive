package emu.grasscutter.game.activity.leylinechallenge;

import com.google.protobuf.CodedOutputStream;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

/**
 * 7.2.0 LeyLineChallengeStageNotify (KKMDHKONBFL, 21710) and LeyLineChallengeSettleNotify
 * (FKBPPJMKPFM, 26544) wire encoders verified against go_proto/7.2.0/deobf-7.2.0.proto.
 */
public final class StygianNativeState {
    private StygianNativeState() {}

    /** One LeyLineChallengeRecord entry for round HUD / settle notifications. */
    public record RoundRecord(
            int costTime, boolean finished, int roundIndex, int uid, List<Integer> avatarIds) {}

    static byte[] encodeRecord(RoundRecord rec) throws IOException {
        // LeyLineChallengeRecord: is_finished = 1, cost_time = 3, team_info_list = 9, KDBLHFFGAJL = 15
        var rb = new ByteArrayOutputStream();
        var ro = CodedOutputStream.newInstance(rb);
        if (rec.finished()) ro.writeBool(1, true);
        if (rec.costTime() != 0) ro.writeUInt32(3, rec.costTime());
        if (rec.uid() != 0 || (rec.avatarIds() != null && !rec.avatarIds().isEmpty())) {
            // LeyLineChallengeRecordTeam: avatar_info_list = 6, uid = 13
            var tb = new ByteArrayOutputStream();
            var to = CodedOutputStream.newInstance(tb);
            if (rec.avatarIds() != null) {
                for (int avatarId : rec.avatarIds()) {
                    // SocialShowAvatarInfo: avatar_id = 1
                    var ab = new ByteArrayOutputStream();
                    var ao = CodedOutputStream.newInstance(ab);
                    ao.writeUInt32(1, avatarId);
                    ao.flush();
                    to.writeByteArray(6, ab.toByteArray());
                }
            }
            if (rec.uid() != 0) to.writeUInt32(13, rec.uid());
            to.flush();
            ro.writeByteArray(9, tb.toByteArray());
        }
        if (rec.roundIndex() != 0) ro.writeUInt32(15, rec.roundIndex());
        ro.flush();
        return rb.toByteArray();
    }

    /**
     * KKMDHKONBFL (21710):
     *   string transaction = 1;
     *   fixed64 stage_begin_time = 2;
     *   GBKBDMFHNIH.Value stage = 4; // 1 = Prepare, 2 = Battle
     *   SceneGalleryInfo JKAFHODFKMK = 9;
     *   repeated LeyLineChallengeRecord record_list = 10;
     *   uint32 difficulty = 12;
     *   uint32 owner_uid = 13;
     *   uint32 _cur_round_num = 14;
     *   repeated LeyLineChallengePlayer player_list = 15; // nickname = 11, uid = 13
     */
    public static BasePacket packet(
            String transaction,
            int owner,
            int difficulty,
            int round,
            boolean battle,
            long stageBeginMillis,
            byte[] galleryInfo,
            List<Player> players,
            List<RoundRecord> records) {
        try {
            var bytes = new ByteArrayOutputStream();
            var out = CodedOutputStream.newInstance(bytes);
            if (transaction != null && !transaction.isEmpty()) out.writeString(1, transaction);
            if (stageBeginMillis != 0) out.writeFixed64(2, stageBeginMillis);
            out.writeUInt32(4, battle ? 2 : 1);
            if (galleryInfo != null && galleryInfo.length > 0) out.writeByteArray(9, galleryInfo);
            if (records != null) {
                for (var rec : records) {
                    out.writeByteArray(10, encodeRecord(rec));
                }
            }
            if (difficulty != 0) out.writeUInt32(12, difficulty);
            if (owner != 0) out.writeUInt32(13, owner);
            if (round != 0) out.writeUInt32(14, round);
            if (players != null) {
                for (var player : players) {
                    var pb = new ByteArrayOutputStream();
                    var po = CodedOutputStream.newInstance(pb);
                    if (player.getNickname() != null) po.writeString(11, player.getNickname());
                    po.writeUInt32(13, player.getUid());
                    po.flush();
                    out.writeByteArray(15, pb.toByteArray());
                }
            }
            out.flush();
            var packet = new BasePacket(PacketOpcodes.LeyLineChallengeStageNotify);
            packet.setData(bytes.toByteArray());
            return packet;
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /**
     * LeyLineChallengeSettleNotify (FKBPPJMKPFM, 26544):
     *   uint32 _cur_round_num = 1;
     *   bool is_new_record = 3;
     *   bool is_succ = 5;
     *   LeyLineChallengeRecord current_record = 9;
     *   repeated LeyLineChallengeAvatarRecord avatar_record_list = 11; // source = 1, avatar_id = 8
     *   uint32 difficulty = 12;
     *   repeated LeyLineChallengeRecord record_list = 15;
     */
    public static BasePacket settle(
            int difficulty,
            int round,
            boolean isSucc,
            boolean isNewRecord,
            RoundRecord currentRecord,
            List<RoundRecord> allRecords,
            List<Integer> avatarIds) {
        try {
            var bytes = new ByteArrayOutputStream();
            var out = CodedOutputStream.newInstance(bytes);
            if (round != 0) out.writeUInt32(1, round);
            if (isNewRecord) out.writeBool(3, true);
            if (isSucc) out.writeBool(5, true);
            if (currentRecord != null) out.writeByteArray(9, encodeRecord(currentRecord));
            if (avatarIds != null) {
                for (int avatarId : avatarIds) {
                    var ab = new ByteArrayOutputStream();
                    var ao = CodedOutputStream.newInstance(ab);
                    ao.writeUInt32(1, 1); // MaxDifficulty
                    ao.writeUInt32(8, avatarId);
                    ao.flush();
                    out.writeByteArray(11, ab.toByteArray());
                }
            }
            if (difficulty != 0) out.writeUInt32(12, difficulty);
            if (allRecords != null) {
                for (var rec : allRecords) {
                    out.writeByteArray(15, encodeRecord(rec));
                }
            }
            out.flush();
            var packet = new BasePacket(PacketOpcodes.LeyLineChallengeSettleNotify);
            packet.setData(bytes.toByteArray());
            return packet;
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
