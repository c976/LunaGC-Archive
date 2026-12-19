package emu.grasscutter.game.home;

import com.google.protobuf.InvalidProtocolBufferException;
import dev.morphia.annotations.Entity;
import dev.morphia.annotations.Id;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.HomeworldDefaultSaveData;
import emu.grasscutter.game.entity.EntityHomeAnimal;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.proto.HomeSceneArrangementInfoOuterClass.HomeSceneArrangementInfo;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Data;
import lombok.experimental.FieldDefaults;

@Entity
@Data
@Builder(builderMethodName = "of")
@FieldDefaults(level = AccessLevel.PRIVATE)
public class HomeSceneItem {
    @Id int sceneId;
    Map<Integer, HomeBlockItem> blockItems;
    Position bornPos;
    Position bornRot;
    Position djinnPos;
    int homeBgmId;
    HomeFurnitureItem mainHouse;
    int tmpVersion;
    // Retain layout fields that are not yet represented by the server's editable model.
    byte[] arrangementData;

    public static HomeSceneItem parseFrom(HomeworldDefaultSaveData defaultItem, int sceneId) {
        return HomeSceneItem.of()
                .sceneId(sceneId)
                .blockItems(
                        defaultItem.getHomeBlockLists().stream()
                                .map(HomeBlockItem::parseFrom)
                                .collect(Collectors.toMap(HomeBlockItem::getBlockId, y -> y)))
                .bornPos(defaultItem.getBornPos())
                .bornRot(
                        defaultItem.getBornRot() == null
                                ? new Position()
                                : defaultItem.getBornRot())
                .djinnPos(
                        defaultItem.getDjinPos() == null
                                ? new Position()
                                : defaultItem.getDjinPos())
                .mainHouse(
                        defaultItem.getMainhouse() == null
                                ? null
                                : HomeFurnitureItem.parseFrom(defaultItem.getMainhouse()))
                .build();
    }

    public void update(HomeSceneArrangementInfo arrangementInfo, Player owner) {
        for (var blockItem : arrangementInfo.getBlockArrangementInfoListList()) {
            var block = this.blockItems.get(blockItem.getBlockId());
            if (block == null) {
                Grasscutter.getLogger()
                        .warn("Could not found the Home Block {}", blockItem.getBlockId());
                continue;
            }
            block.update(blockItem, owner);
            this.blockItems.put(blockItem.getBlockId(), block);
        }

        this.bornPos = new Position(arrangementInfo.getBornPos());
        this.bornRot = new Position(arrangementInfo.getBornRot());
        this.djinnPos = new Position(arrangementInfo.getDjinnPos());
        this.homeBgmId = arrangementInfo.getBgmId();

        if (!this.isRoom() && arrangementInfo.hasMainHouse()) {
            this.mainHouse = HomeFurnitureItem.parseFrom(arrangementInfo.getMainHouse());
        }

        this.tmpVersion = arrangementInfo.getTmpVersion();
        this.arrangementData = arrangementInfo.toByteArray();
    }

    public int getRoomSceneId() {
        if (this.isRoom()) {
            return 0;
        }
        var house = mainHouse == null ? null : mainHouse.getAsItem();
        if (house != null && house.getRoomSceneId() != 0) {
            return house.getRoomSceneId();
        }
        var defaults = GameData.getHomeworldDefaultSaveData().get(sceneId);
        var defaultHouse = defaults == null ? null : defaults.getMainhouse();
        var defaultItem =
                defaultHouse == null ? null : GameData.getItemDataMap().get(defaultHouse.getId());
        return defaultItem == null ? 0 : defaultItem.getRoomSceneId();
    }

    public boolean isRoom() {
        var scene = GameData.getSceneDataMap().get(sceneId);
        if (scene != null) {
            return scene.getSceneType() == SceneType.SCENE_HOME_ROOM;
        }
        return sceneId >= 2200 && sceneId < 2300;
    }

    @Nullable public Position getTeleportPointPos(int guid) {
        return this.getBlockItems().values().stream()
                .map(HomeBlockItem::getDeployFurnitureList)
                .flatMap(Collection::stream)
                .filter(homeFurnitureItem -> homeFurnitureItem.getGuid() == guid)
                .map(HomeFurnitureItem::getSpawnPos)
                .findFirst()
                .orElse(null);
    }

    public List<EntityHomeAnimal> getAnimals(Scene scene) {
        return this.blockItems.values().stream()
                .map(HomeBlockItem::getDeployAnimalList)
                .flatMap(Collection::stream)
                .filter(homeAnimalItem ->
                        GameData.getHomeWorldAnimalDataMap()
                                .containsKey(homeAnimalItem.getFurnitureId()))
                .map(homeAnimalItem -> {
                    return new EntityHomeAnimal(
                            scene,
                            GameData.getHomeWorldAnimalDataMap()
                                    .get(homeAnimalItem.getFurnitureId()),
                            homeAnimalItem.getSpawnPos(),
                            homeAnimalItem.getSpawnRot());
                })
                .toList();
    }

    public int calComfort() {
        return this.blockItems.values().stream().mapToInt(HomeBlockItem::calComfort).sum();
    }

    public List<HomeMarkPointProtoFactory> getMarkPointProtoFactories() {
        var markers = new ArrayList<HomeMarkPointProtoFactory>();
        this.blockItems
                .values()
                .forEach(block -> markers.addAll(block.getMarkPointProtoFactories()));
        // Modern clients also send the house in the deployed list, with its usable GUID.
        // Older saves may contain it only in mainHouse; use that as a fallback without duplicates.
        if (mainHouse != null
                && markers.stream()
                        .noneMatch(marker ->
                                marker.adjustByFurnitureId() == SpecialFurnitureType.Apartment)) {
            markers.add(mainHouse);
        }
        return markers;
    }

    public HomeSceneArrangementInfo toProto() {
        var proto = HomeSceneArrangementInfo.newBuilder();
        if (arrangementData != null) {
            try {
                proto.mergeFrom(arrangementData);
            } catch (InvalidProtocolBufferException exception) {
                Grasscutter.getLogger()
                        .warn("Invalid saved home layout for scene {}", sceneId, exception);
                proto.clear();
            }
        }
        proto.clearBlockArrangementInfoList().clearMainHouse();
        blockItems.values().forEach(b -> proto.addBlockArrangementInfoList(b.toProto()));

        proto.setComfortValue(calComfort())
                .setBornPos(bornPos.toProto())
                .setBornRot(bornRot == null ? new Position().toProto() : bornRot.toProto())
                .setDjinnPos(djinnPos.toProto())
                .setSceneId(sceneId)
                .setBgmId(homeBgmId)
                .setTmpVersion(tmpVersion);

        if (mainHouse != null) {
            proto.setMainHouse(mainHouse.toProto());
        }
        return proto.build();
    }
}
