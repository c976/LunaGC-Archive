package emu.grasscutter.game.managers.mapmark;

import emu.grasscutter.config.Configuration;
import emu.grasscutter.game.player.*;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.proto.MapMarkPointTypeOuterClass.MapMarkPointType;
import emu.grasscutter.net.proto.MarkMapReqOuterClass.MarkMapReq;
import emu.grasscutter.net.proto.MarkMapReqOuterClass.MarkMapReq.Operation;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.event.player.PlayerTeleportEvent.TeleportType;
import emu.grasscutter.server.packet.send.*;
import java.util.Map;

public class MapMarksManager extends BasePlayerManager {
    public static final int mapMarkMaxCount = 150;

    public MapMarksManager(Player player) {
        super(player);
    }

    public Map<String, MapMark> getMapMarks() {
        return this.getPlayer().getMapMarks();
    }

    public synchronized void handleMapMarkReq(MarkMapReq req) {
        Operation op = req.getOp();
        Retcode retcode = Retcode.RET_SUCC;
        switch (op) {
            case Operation_ADD -> {
                MapMark createMark = new MapMark(req.getMark());
                // keep teleporting functionality on fishhook mark.
                if (Configuration.GAME_OPTIONS.fishhookTeleport
                        && createMark.getMapMarkPointType()
                                == MapMarkPointType.MapMarkPointType_FISH_POOL) {
                    this.teleport(player, createMark);
                    return;
                }
                if (findStoredKey(createMark) != null) {
                    retcode = Retcode.RET_MARK_ALREADY_EXISTS;
                } else if (!addMapMark(createMark)) {
                    retcode = Retcode.RET_MARK_OVERFLOW;
                }
            }
            case Operation_MOD -> {
                retcode = moveMapMark(new MapMark(req.getOld()), new MapMark(req.getMark()));
            }
            case Operation_DEL -> {
                String key = findStoredKey(new MapMark(req.getMark()));
                if (key == null) retcode = Retcode.RET_MARK_NOT_EXISTS;
                else getMapMarks().remove(key);
            }
            case Operation_GET -> {}
            default -> retcode = Retcode.RET_MARK_UNKNOWN_TYPE;
        }
        if (op != Operation.Operation_GET && retcode == Retcode.RET_SUCC) {
            this.save();
        }
        player.getSession().send(new PacketMarkMapRsp(this.getMapMarks(), retcode));
    }

    private static String legacyKey(Position position) {
        return "x" + (int) position.getX() + "z" + (int) position.getZ();
    }

    private static String markKey(MapMark mark) {
        return "s" + mark.getSceneId() + "l" + mark.getMapLayerId() + legacyKey(mark.getPosition());
    }

    private String findStoredKey(MapMark mark) {
        var marks = getMapMarks();
        String key = markKey(mark);
        if (marks.containsKey(key)) return key;
        String oldKey = legacyKey(mark.getPosition());
        MapMark stored = marks.get(oldKey);
        return stored != null && key.equals(markKey(stored)) ? oldKey : null;
    }

    public synchronized boolean addMapMark(MapMark mark) {
        if (getMapMarks().size() >= mapMarkMaxCount || findStoredKey(mark) != null) return false;
        getMapMarks().put(markKey(mark), mark);
        return true;
    }

    private Retcode moveMapMark(MapMark oldMark, MapMark newMark) {
        String sourceKey = findStoredKey(oldMark);
        if (sourceKey == null) return Retcode.RET_MARK_NOT_EXISTS;
        String occupiedKey = findStoredKey(newMark);
        if (occupiedKey != null && !sourceKey.equals(occupiedKey)) {
            return Retcode.RET_MARK_ALREADY_EXISTS;
        }
        getMapMarks().remove(sourceKey);
        getMapMarks().put(markKey(newMark), newMark);
        return Retcode.RET_SUCC;
    }

    private void teleport(Player player, MapMark mapMark) {
        float y;
        try {
            y = Float.parseFloat(mapMark.getName());
        } catch (Exception e) {
            y = 300;
        }

        Position pos = mapMark.getPosition();
        player.getWorld()
                .transferPlayerToScene(
                        player,
                        mapMark.getSceneId(),
                        TeleportType.MAP,
                        new Position(pos.getX(), y, pos.getZ()));
        player.getScene().broadcastPacket(new PacketSceneEntityAppearNotify(player));
    }
}
