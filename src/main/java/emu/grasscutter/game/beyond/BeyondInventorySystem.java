package emu.grasscutter.game.beyond;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.proto.BDCGCFADGKBOuterClass.BDCGCFADGKB;
import emu.grasscutter.net.proto.BHPINMNMLDIOuterClass.BHPINMNMLDI;
import emu.grasscutter.net.proto.BMMLJLLBLFAOuterClass.BMMLJLLBLFA;
import emu.grasscutter.net.proto.BeyondOwnedCostumeInfoOuterClass.BeyondOwnedCostumeInfo;
import emu.grasscutter.net.proto.GMHCCPBEBGBOuterClass.GMHCCPBEBGB;
import emu.grasscutter.net.proto.KPIHCLPPNAPOuterClass.KPIHCLPPNAP;
import emu.grasscutter.net.proto.PLAMDHLIDCCOuterClass.PLAMDHLIDCC;
import emu.grasscutter.server.packet.send.PacketBeyondHallTemplatesNotify;
import emu.grasscutter.server.packet.send.PacketBeyondHallUnlockNotify;
import emu.grasscutter.server.packet.send.PacketBeyondInventoryDataNotify;
import java.util.Map;
import java.util.TreeMap;

public final class BeyondInventorySystem {
    private BeyondInventorySystem() {}

    public record GrantResult(int definitions, int uniqueUnlocks, long stored, long rejected) {}

    public static GrantResult grantAll(Player player, int amount) {
        if (amount <= 0) throw new IllegalArgumentException("Amount must be positive");
        var catalog = BeyondItemCatalog.data();
        if (catalog.items().isEmpty())
            throw new IllegalStateException("Beyond item resources are unavailable");
        int newUnlocks;
        long stored = 0;
        long rejected = 0;
        synchronized (player) {
            var state = player.getBeyondInventory();
            int before = uniqueCount(state);
            int now = (int) (System.currentTimeMillis() / 1000);
            for (var item : catalog.items().values()) {
                if (item.useOnGain() && applyUnlock(state, item, now)) continue;
                int previous = state.getMaterials().getOrDefault(item.id(), 0);
                int addition =
                        (int) Math.min(amount, Math.max(0L, (long) item.inventoryStackLimit() - previous));
                if (addition > 0) state.getMaterials().put(item.id(), previous + addition);
                stored += addition;
                rejected += (long) amount - addition;
            }
            for (int id : catalog.currencies()) {
                int previous = state.getMaterials().getOrDefault(id, 0);
                int addition = (int) Math.min(amount, Integer.MAX_VALUE - (long) previous);
                if (addition > 0) state.getMaterials().put(id, previous + addition);
                stored += addition;
                rejected += (long) amount - addition;
            }
            newUnlocks = uniqueCount(state) - before;
        }
        // The ordinary Beyond selection chest still belongs to the normal inventory. History
        // updates are recorded in memory and persisted by the single save below, not once per item.
        for (int id : catalog.ordinaryMaterials()) {
            var data = GameData.getItemDataMap().get(id);
            if (data == null) {
                rejected += amount;
                continue;
            }
            int count = Math.min(amount, Math.max(0, data.getInventoryStackLimit()));
            if (count > 0
                    && player.getInventory()
                            .addItemWithoutSavingHistory(
                                    new GameItem(data, count), ActionReason.SubfieldDrop)) {
                stored += count;
                rejected += (long) amount - count;
            } else rejected += amount;
        }
        player.save();
        player.sendPacket(new PacketBeyondInventoryDataNotify(player));
        player.sendPacket(new PacketBeyondHallTemplatesNotify());
        player.sendPacket(new PacketBeyondHallUnlockNotify());
        return new GrantResult(
                catalog.items().size()
                        + catalog.currencies().size()
                        + catalog.ordinaryMaterials().size(),
                newUnlocks,
                stored,
                rejected);
    }

    private static int uniqueCount(BeyondInventoryState state) {
        return state.getCostumes().size()
                + state.getSuits().size()
                + state.getDrawings().size()
                + state.getPoses().size()
                + state.getEmojis().size()
                + state.getTransferEffects().size()
                + state.getHallThemes().size();
    }

    private static boolean applyUnlock(
            BeyondInventoryState state, BeyondItemCatalog.Item item, int now) {
        if (item.uses().isEmpty()) return false;
        for (var use : item.uses()) {
            var parameters = use.parameters();
            if (parameters.isEmpty()) return false;
            switch (use.operation()) {
                case "BYD_MATERIAL_USE_GAIN_COSTUME" -> {
                    for (int id : parameters)
                        if (BeyondItemCatalog.data().costumes().containsKey(id))
                            state.getCostumes().putIfAbsent(id, now);
                }
                case "BYD_MATERIAL_USE_GAIN_COSTUME_SUIT" -> {
                    for (int id : parameters) {
                        var pieces = BeyondItemCatalog.data().suits().get(id);
                        if (pieces == null) return false;
                        state.getSuits().putIfAbsent(id, now);
                        for (int piece : pieces) state.getCostumes().putIfAbsent(piece, now);
                    }
                }
                case "BYD_MATERIAL_USE_GAIN_COSTUME_DRAWING" ->
                        parameters.forEach(id -> state.getDrawings().putIfAbsent(id, now));
                case "BYD_MATERIAL_USE_GAIN_POSE" ->
                        parameters.forEach(id -> state.getPoses().putIfAbsent(id, now));
                case "BYD_MATERIAL_USE_GAIN_EMOJI" ->
                        parameters.forEach(id -> state.getEmojis().putIfAbsent(id, now));
                case "BYD_MATERIAL_USE_GAIN_TRANSFER_EFFECT" ->
                        parameters.forEach(id -> state.getTransferEffects().putIfAbsent(id, now));
                case "BYD_MATERIAL_USE_UNLOCK_PRIVATE_HALL" ->
                        state.getHallThemes().addAll(parameters);
                default -> {
                    return false;
                }
            }
        }
        return true;
    }

    public static boolean ownsCostume(
            Player player, int avatarId, int costumeId, boolean clothing) {
        if (player == null) return false;
        var costume = BeyondItemCatalog.data().costumes().get(costumeId);
        String body = avatarId == 10000117 ? "BODY_BOY" : avatarId == 10000118 ? "BODY_GIRL" : "";
        synchronized (player) {
            return costume != null
                    && !body.isEmpty()
                    && costume.clothing() == clothing
                    && (costume.bodies().isEmpty() || costume.bodies().contains(body))
                    && player.getBeyondInventory().getCostumes().containsKey(costumeId);
        }
    }

    public static PLAMDHLIDCC snapshot(Player player) {
        synchronized (player) {
            var state = player.getBeyondInventory();
            var data = PLAMDHLIDCC.newBuilder().putAllNFDNIEOLBOE(state.getMaterials());
            // Starting appearance remains available on accounts that have never run a grant
            // command.
            var costumes = new TreeMap<>(state.getCostumes());
            for (var avatar : player.getAvatars()) {
                var outfit = BeyondAvatarSystem.outfit(avatar);
                if (outfit == null) continue;
                outfit.getCostumeSet()
                        .getPieceInfoList()
                        .forEach(piece -> costumes.putIfAbsent(piece.getCostumeId(), 0));
                outfit.getMakeupSet()
                        .getPieceInfoList()
                        .forEach(piece -> costumes.putIfAbsent(piece.getCostumeId(), 0));
            }
            costumes.forEach((id, time) ->
                    data.addGGLPFPHKDLF(
                            BeyondOwnedCostumeInfo.newBuilder()
                                    .setCostumeId(id)
                                    .setObtainTime(time)));
            sorted(state.getSuits())
                    .forEach((id, time) ->
                            data.addHFEGJAEDANM(
                                    BMMLJLLBLFA
                                            .newBuilder()
                                            .setEEBNPDMBDPF(id)
                                            .setObtainTime(time)));
            sorted(state.getDrawings())
                    .forEach((id, time) ->
                            data.addDEJPKKGFBIB(
                                    BDCGCFADGKB
                                            .newBuilder()
                                            .setKBIAOLBOADB(id)
                                            .setObtainTime(time)));
            sorted(state.getPoses())
                    .forEach((id, time) ->
                            data.addAHKINKOGLJN(
                                    BHPINMNMLDI.newBuilder().setPoseId(id).setObtainTime(time)));
            sorted(state.getEmojis())
                    .forEach((id, time) ->
                            data.addMMBNDNKGEDD(
                                    KPIHCLPPNAP
                                            .newBuilder()
                                            .setBGLLMEOJFOO(id)
                                            .setObtainTime(time)));
            sorted(state.getTransferEffects())
                    .forEach((id, time) ->
                            data.addLAINGBDDAIG(
                                    GMHCCPBEBGB
                                            .newBuilder()
                                            .setBIMBAFAEBNC(id)
                                            .setObtainTime(time)));
            return data.build();
        }
    }

    private static Map<Integer, Integer> sorted(Map<Integer, Integer> source) {
        return new TreeMap<>(source);
    }
}
