package emu.grasscutter.game.home;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.protobuf.CodedOutputStream;
import com.mongodb.client.MongoClients;
import dev.morphia.Morphia;
import dev.morphia.mapping.MapperOptions;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.database.MorphiaDocuments;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.proto.HomeSceneArrangementInfoOuterClass.HomeSceneArrangementInfo;
import emu.grasscutter.net.proto.HomeUpdateArrangementInfoRspOuterClass.HomeUpdateArrangementInfoRsp;
import emu.grasscutter.server.packet.send.PacketHomeUpdateArrangementInfoRsp;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import org.junit.jupiter.api.Test;

final class HomeArrangementPersistenceTest {
    @Test
    @SuppressWarnings("removal")
    void nativeSaveRetainsFurnitureRotationAndLayoutMetadataThroughBsonReload() throws Exception {
        // Replay the native wire slots observed in the user's realm 2008 save at 00:30:36.
        var input = nativeArrangement();
        assertEquals(2, input.getBlockArrangementInfoList(0).getDeployFurniureListCount());
        assertEquals(1, input.getBlockPlacePosListCount());
        var scene = emptyScene(2008);
        scene.update(input, null);
        assertEquals(2, scene.getBlockItems().get(1).getDeployFurnitureList().size());
        assertEquals(38f, scene.getBornRot().getY());
        assertEquals(
                373501,
                scene.getBlockItems().get(1).getDeployFurnitureList().getFirst().getFurnitureId());

        // Use Morphia's real BSON codec without connecting to or modifying the player's database.
        try (var client = MongoClients.create("mongodb://127.0.0.1:1")) {
            var datastore =
                    Morphia.createDatastore(
                            client, "test", MapperOptions.builder().storeEmpties(true).build());
            datastore
                    .getMapper()
                    .map(
                            HomeSceneItem.class,
                            HomeBlockItem.class,
                            HomeFurnitureItem.class,
                            HomeAnimalItem.class,
                            HomeNPCItem.class,
                            Position.class);
            var restored =
                    MorphiaDocuments.fromDocument(
                            datastore,
                            HomeSceneItem.class,
                            MorphiaDocuments.toDocument(datastore, scene));
            var output = restored.toProto();
            assertEquals(input.getBlockPlacePosListList(), output.getBlockPlacePosListList());
            assertEquals(input.getUnknownFields(), output.getUnknownFields());
            assertEquals(input.getBornRot(), output.getBornRot());
            assertEquals(input.getMainHouse(), output.getMainHouse());
            assertEquals(
                    input.getBlockArrangementInfoList(0).getDeployFurniureListList(),
                    output.getBlockArrangementInfoList(0).getDeployFurniureListList());
            assertEquals(
                    input.getBlockArrangementInfoList(0).getPersistentFurnitureListList(),
                    output.getBlockArrangementInfoList(0).getPersistentFurnitureListList());
            assertEquals(
                    input.getBlockArrangementInfoList(0).getUnknownFields(),
                    output.getBlockArrangementInfoList(0).getUnknownFields());
            assertNotNull(restored.getTeleportPointPos(200801000));
            // The raw snapshot must not reintroduce a furniture item explicitly removed later.
            restored.getBlockItems().get(1).setDeployFurnitureList(List.of());
            assertEquals(
                    0,
                    restored.toProto().getBlockArrangementInfoList(0).getDeployFurniureListCount());
        }
    }

    @Test
    void outdoorSceneWithNoPreviousHouseStillAcceptsThePlacedHouse() throws Exception {
        var scene = emptyScene(2008);
        assertFalse(scene.isRoom());
        assertEquals(0, scene.getRoomSceneId());
        scene.update(nativeArrangement(), null);
        assertEquals(375103, scene.getMainHouse().getFurnitureId());
        assertTrue(emptyScene(2202).isRoom());
    }

    @Test
    void mapIncludesTeleporterAndOneHouseAndSupportsLegacyHouseOnlySaves() throws Exception {
        // Initialize the class before the resource arrives; classification must not cache an empty
        // set.
        HomeFurnitureItem.of().furnitureId(375103).build().adjustByFurnitureId();
        var old =
                GameData.getItemDataMap()
                        .put(
                                375103,
                                new Gson()
                                        .fromJson(
                                                "{\"id\":375103,\"specialFurnitureType\":\"Apartment\",\"roomSceneId\":2202}",
                                                ItemData.class));
        try {
            var scene = emptyScene(2008);
            scene.update(nativeArrangement(), null);
            var marks =
                    scene.getMarkPointProtoFactories().stream()
                            .filter(HomeMarkPointProtoFactory::isProtoConvertible)
                            .map(HomeMarkPointProtoFactory::toMarkPointProto)
                            .toList();
            assertEquals(
                    List.of(3, 6, 8), marks.stream().map(mark -> mark.getFurnitureType()).toList());
            assertEquals(
                    List.of(200801000, 200801001, 200801002),
                    marks.stream().map(mark -> mark.getGuid()).toList());
            assertEquals(2202, scene.getRoomSceneId());
            scene.getBlockItems().get(1).setDeployFurnitureList(List.of());
            assertEquals(
                    1,
                    scene.getMarkPointProtoFactories().stream()
                            .filter(marker ->
                                    marker.adjustByFurnitureId() == SpecialFurnitureType.Apartment)
                            .count());
        } finally {
            if (old == null) GameData.getItemDataMap().remove(375103);
            else GameData.getItemDataMap().put(375103, old);
        }
    }

    @Test
    void rejectedSaveUsesTheNativeResponseRetcodeSlot() throws Exception {
        assertArrayEquals(new byte[] {72, 1}, new PacketHomeUpdateArrangementInfoRsp(1).getData());
        assertEquals(1, HomeUpdateArrangementInfoRsp.parseFrom(new byte[] {72, 1}).getRetcode());
    }

    static HomeSceneItem emptyScene(int sceneId) {
        return HomeSceneItem.of()
                .sceneId(sceneId)
                .blockItems(
                        new HashMap<>(
                                java.util.Map.of(
                                        1, HomeBlockItem.of().blockId(1).unlocked(true).build())))
                .bornPos(new Position())
                .bornRot(new Position())
                .djinnPos(new Position())
                .build();
    }

    static HomeSceneArrangementInfo nativeArrangement() throws IOException {
        var teleporter = furniture(373501, 200801000);
        var house = furniture(375103, 200801001);
        var block =
                wire(out -> {
                    out.writeByteArray(1, teleporter);
                    out.writeByteArray(1, house);
                    out.writeUInt32(4, 1);
                    // A second native furniture list and an unmodeled block field must also
                    // survive.
                    out.writeByteArray(9, furniture(368134, 200801002));
                    out.writeUInt32(101, 7);
                });
        return HomeSceneArrangementInfo.parseFrom(
                wire(out -> {
                    out.writeUInt32(1, 2008);
                    out.writeByteArray(3, vector(521, 445, 245));
                    out.writeBool(4, true);
                    out.writeByteArray(5, vector(515.203f, 444.43338f, 216.07352f));
                    out.writeByteArray(6, furniture(375103, 0));
                    out.writeByteArray(7, vector(0, 38, 0));
                    out.writeUInt32(12, 3);
                    out.writeByteArray(14, vector(504.203f, 444.43338f, 211.57352f));
                    out.writeByteArray(15, block);
                    out.writeByteArray(512, new byte[0]);
                    out.writeByteArray(
                            1093,
                            wire(place -> {
                                place.writeByteArray(1, vector(528.6f, 525.9f, 329.3f));
                                place.writeByteArray(2, vector(512.9f, 444, 243));
                                place.writeUInt32(3, 1);
                            }));
                }));
    }

    private static byte[] furniture(int id, int guid) throws IOException {
        return wire(out -> {
            out.writeByteArray(2, new byte[0]);
            out.writeByteArray(3, vector(512.9f, 444.43338f, 243.473f));
            if (guid != 0) out.writeUInt32(7, guid);
            out.writeUInt32(10, id);
            out.writeUInt32(11, 2);
        });
    }

    private static byte[] vector(float x, float y, float z) throws IOException {
        return wire(out -> {
            if (x != 0) out.writeFloat(1, x);
            if (y != 0) out.writeFloat(2, y);
            if (z != 0) out.writeFloat(3, z);
        });
    }

    private static byte[] wire(WireWriter writer) throws IOException {
        var bytes = new ByteArrayOutputStream();
        var out = CodedOutputStream.newInstance(bytes);
        writer.write(out);
        out.flush();
        return bytes.toByteArray();
    }

    @FunctionalInterface
    private interface WireWriter {
        void write(CodedOutputStream out) throws IOException;
    }
}
