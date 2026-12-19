package emu.grasscutter.game.activity.leylinechallenge;

import com.google.protobuf.CodedOutputStream;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * 7.2.0 Gallery wire packets verified against go_proto/7.2.0/deobf-7.2.0.proto:
 * - GalleryInitNotify (21625): gallery_id = 5
 * - GalleryStartNotify (21594): owner_uid = 3, gallery_id = 4, end_time = 10, start_time = 12, player_count = 14
 * - GalleryStopNotify (20042): gallery_id = 9, _stop_reason = 14
 * - SceneGalleryInfoNotify (7446 / LEPNLGLCACA): gallery_info = 6
 * - GetAllSceneGalleryInfoRsp (29016): gallery_info_list = 10, retcode = 14
 * - SceneGalleryInfo: gallery_id = 1, stage = 8, end_time = 9, owner_uid = 12, player_count = 13, start_time = 14
 */
public final class StygianGalleryPackets {
    public static final int STAGE_PRESTART = 1;
    public static final int STAGE_START = 2;

    private StygianGalleryPackets() {}

    public static int gallery(int sceneId, boolean battle) {
        int arenaOffset = Math.max(0, Math.min(2, sceneId - 30002));
        return 83301 + arenaOffset * 2 + (battle ? 1 : 0);
    }

    public static byte[] info(
            int gallery, int owner, int players, int stage, int startTime, int endTime) {
        return StygianProtocol.packet(
                        1,
                        1,
                        gallery,
                        8,
                        stage,
                        9,
                        endTime,
                        12,
                        owner,
                        13,
                        players,
                        14,
                        startTime)
                .getData();
    }

    public static BasePacket init(int gallery) {
        return StygianProtocol.packet(PacketOpcodes._GalleryInitNotify, 5, gallery);
    }

    public static BasePacket start(
            int gallery, int owner, int players, int startTime, int endTime) {
        return StygianProtocol.packet(
                PacketOpcodes.GalleryStartNotify,
                3,
                owner,
                4,
                gallery,
                10,
                endTime,
                12,
                startTime,
                14,
                players);
    }

    public static BasePacket stop(int gallery, int reason) {
        return StygianProtocol.packet(PacketOpcodes.GalleryStopNotify, 9, gallery, 14, reason);
    }

    public static BasePacket nested(int opcode, int fieldNumber, byte[] data) {
        try {
            var bytes = new ByteArrayOutputStream();
            var out = CodedOutputStream.newInstance(bytes);
            out.writeByteArray(fieldNumber, data);
            out.flush();
            var packet = new BasePacket(opcode);
            packet.setData(bytes.toByteArray());
            return packet;
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static BasePacket notify(
            int gallery, int owner, int players, int stage, int startTime, int endTime) {
        return nested(
                PacketOpcodes.SceneGalleryInfoNotify,
                6,
                info(gallery, owner, players, stage, startTime, endTime));
    }

    public static BasePacket list(
            int gallery, int owner, int players, int stage, int startTime, int endTime) {
        return nested(
                PacketOpcodes.GetAllSceneGalleryInfoRsp,
                10,
                info(gallery, owner, players, stage, startTime, endTime));
    }
}
