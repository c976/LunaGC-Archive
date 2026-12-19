package emu.grasscutter.game.beyond;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.protobuf.InvalidProtocolBufferException;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.proto.BeyondCostumePieceInfo._BeyondCostumePieceInfo;
import emu.grasscutter.net.proto.BeyondCostumeSetDetail._BeyondCostumeSetDetail;
import emu.grasscutter.net.proto.BeyondCostumeSetInfo._BeyondCostumeSetInfo;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.utils.FileUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;

/** Local Beyond character preference and the resource pack's starter mannequin outfits. */
public final class BeyondAvatarSystem {
    private BeyondAvatarSystem() {}

    private record Definition(
            _BeyondCostumeSetInfo outfit, Set<Integer> clothes, Set<Integer> makeup) {}

    private static final class Definitions {
        static final Map<Integer, Definition> DATA = load();

        private static Map<Integer, Definition> load() {
            try {
                var items = new HashMap<Integer, JsonObject>();
                try (var reader =
                        Files.newBufferedReader(
                                FileUtils.getExcelPath("BeyondCostumeExcelConfigData.json"))) {
                    for (var element : JsonParser.parseReader(reader).getAsJsonArray()) {
                        var row = element.getAsJsonObject();
                        items.put(row.get("costumeId").getAsInt(), row);
                    }
                }
                var result = new HashMap<Integer, Definition>();
                try (var reader =
                        Files.newBufferedReader(
                                FileUtils.getExcelPath("BeyondCreateAvatarExcelConfigData.json"))) {
                    for (var element : JsonParser.parseReader(reader).getAsJsonArray()) {
                        var row = element.getAsJsonObject();
                        int avatarId =
                                switch (row.get("bodyType").getAsString()) {
                                    case "BODY_BOY" -> 10000117;
                                    case "BODY_GIRL" -> 10000118;
                                    default -> 0;
                                };
                        if (avatarId == 0
                                || !row.has("GCIFCKAGDFP")
                                || row.getAsJsonArray("GCIFCKAGDFP").isEmpty()) continue;
                        var preset =
                                row.getAsJsonArray("GCIFCKAGDFP")
                                        .get(0)
                                        .getAsJsonObject()
                                        .getAsJsonArray("JCOFIJPMDOH");
                        var clothes = _BeyondCostumeSetDetail.newBuilder();
                        var makeup = _BeyondCostumeSetDetail.newBuilder();
                        var allowedClothes = new HashSet<Integer>();
                        var allowedMakeup = new HashSet<Integer>();
                        for (var idValue : preset) {
                            int id = idValue.getAsInt();
                            var item = items.get(id);
                            if (item == null) continue;
                            var piece = _BeyondCostumePieceInfo.newBuilder().setCostumeId(id);
                            if (isClothing(item)) {
                                clothes.addPieceInfo(piece);
                                allowedClothes.add(id);
                            } else {
                                makeup.addPieceInfo(piece);
                                allowedMakeup.add(id);
                            }
                        }
                        // The creator's starting face/hair choices, not the entire gacha wardrobe.
                        if (row.has("FOIBHCHNNEM"))
                            for (var idValue : row.getAsJsonArray("FOIBHCHNNEM")) {
                                int id = idValue.getAsInt();
                                var item = items.get(id);
                                if (item != null && !isClothing(item)) allowedMakeup.add(id);
                            }
                        result.put(
                                avatarId,
                                new Definition(
                                        _BeyondCostumeSetInfo.newBuilder()
                                                .setCostumeSet(clothes)
                                                .setMakeupSet(makeup)
                                                .build(),
                                        Set.copyOf(allowedClothes),
                                        Set.copyOf(allowedMakeup)));
                    }
                }
                return Map.copyOf(result);
            } catch (IOException | RuntimeException error) {
                Grasscutter.getLogger().warn("Cannot load Beyond starter outfits", error);
                return Map.of();
            }
        }

        private static boolean isClothing(JsonObject item) {
            if (!item.has("NIHIONHKJFH")) return false;
            for (var slot : item.getAsJsonArray("NIHIONHKJFH")) {
                var row = slot.getAsJsonObject();
                if (!row.has("NIGAGANHPHI")) continue;
                for (var name : row.getAsJsonArray("NIGAGANHPHI")) {
                    if (Set.of("UpperCloth", "LowerCloth", "Shoes").contains(name.getAsString()))
                        return true;
                }
            }
            return false;
        }
    }

    public static _BeyondCostumeSetInfo outfit(Avatar avatar) {
        if (avatar.getAvatarId() != 10000117 && avatar.getAvatarId() != 10000118) return null;
        var definition = Definitions.DATA.get(avatar.getAvatarId());
        if (definition == null) return null;
        if (avatar.getBeyondCostumeSet() != null) {
            try {
                return _BeyondCostumeSetInfo.parseFrom(avatar.getBeyondCostumeSet());
            } catch (InvalidProtocolBufferException ignored) {
                /* Fall back to the starter outfit. */
            }
        }
        return definition.outfit();
    }

    public static Retcode saveOutfit(Avatar avatar, _BeyondCostumeSetInfo value) {
        return saveOutfit(avatar.getPlayer(), avatar, value);
    }

    public static Retcode saveOutfit(Player player, Avatar avatar, _BeyondCostumeSetInfo value) {
        var definition = Definitions.DATA.get(avatar.getAvatarId());
        if (definition == null
                || value.getDataIndex() != 0
                || !validPieces(
                        value.getCostumeSet(),
                        definition.clothes(),
                        player,
                        avatar.getAvatarId(),
                        true)
                || !validPieces(
                        value.getMakeupSet(),
                        definition.makeup(),
                        player,
                        avatar.getAvatarId(),
                        false)) return Retcode.RET_BEYOND_COSTUME_SETTING_INVALID;
        if (value.getCostumeSet().getPieceInfoCount() == 0
                || value.getMakeupSet().getPieceInfoCount() == 0)
            return Retcode.RET_BEYOND_COSTUME_SETTING_INVALID;
        avatar.setBeyondCostumeSet(value.toByteArray());
        avatar.save();
        return Retcode.RET_SUCC;
    }

    private static boolean validPieces(
            _BeyondCostumeSetDetail detail,
            Set<Integer> allowed,
            Player player,
            int avatarId,
            boolean clothing) {
        var unique = new HashSet<String>();
        for (var piece : detail.getPieceInfoList()) {
            if ((!allowed.contains(piece.getCostumeId())
                            && !BeyondInventorySystem.ownsCostume(
                                    player, avatarId, piece.getCostumeId(), clothing))
                    || !unique.add(piece.getCostumeId() + ":" + piece.getCostumeSlotIndex()))
                return false;
        }
        return true;
    }

    public static Retcode selectAvatar(Player player, long guid) {
        var avatar = player.getAvatars().getAvatarByGuid(guid);
        if (avatar == null) return Retcode.RET_CAN_NOT_FIND_AVATAR;
        if (BeyondHallSystem.isHallScene(player.getSceneId())) {
            if (avatar.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP) <= 0)
                return Retcode.RET_AVATAR_NOT_ALIVE;
            var team = player.getTeamManager();
            if (team == null
                    || team.isUsingTrialTeam()
                    || (team.hasTemporaryTeam() && !player.isBeyondPartyActive()))
                return Retcode.RET_HALL_IN_DUNGEON;
        }
        long previous = player.getBeyondAvatarGuid();
        player.setBeyondAvatarGuid(guid);
        try {
            onSceneEntryDone(player);
        } catch (RuntimeException error) {
            player.setBeyondAvatarGuid(previous);
            throw error;
        }
        player.save();
        return Retcode.RET_SUCC;
    }

    public static void onSceneEntryDone(Player player) {
        var team = player.getTeamManager();
        if (team == null) return;
        if (!BeyondHallSystem.isHallScene(player.getSceneId())) {
            if (player.isBeyondPartyActive()) {
                team.setCurrentCharacterIndex(player.getBeyondPartyPreviousIndex());
                team.cleanTemporaryTeam();
                player.setBeyondPartyActive(false);
            }
            return;
        }
        long guid = player.getBeyondAvatarGuid();
        if (guid == 0
                || player.getAvatars().getAvatarByGuid(guid) == null
                || team.isUsingTrialTeam()
                || (team.hasTemporaryTeam() && !player.isBeyondPartyActive())) return;
        if (!player.isBeyondPartyActive())
            player.setBeyondPartyPreviousIndex(team.getCurrentCharacterIndex());
        team.setupTemporaryTeam(List.of(List.of(guid)));
        player.setBeyondPartyActive(true);
        team.useTemporaryTeam(0);
    }
}
