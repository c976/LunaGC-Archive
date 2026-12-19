package emu.grasscutter.game.beyond;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.CodedInputStream;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.net.proto.LGBAAILOFOGOuterClass.LGBAAILOFOG;
import emu.grasscutter.server.packet.send.PacketBeyondHandbookDataNotify;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class BeyondHandbookTest {
    @Test
    @Tag("integration") // Audits the external 7.2 resource pack, not the empty startup fixture.
    void initialGuideContainsTheTenActiveResourceTasksWithoutClaimingUnearnedProgress()
            throws Exception {
        var state = BeyondHandbook.initialState();
        assertEquals(
                IntStream.rangeClosed(1, 10).boxed().toList(),
                state.getMOACOEINDFAList().stream().map(t -> t.getFNJNNGLACCH()).toList());
        assertTrue(
                state.getMOACOEINDFAList().stream()
                        .allMatch(t ->
                                t.getStatus() == LGBAAILOFOG.Value.Unfinished
                                        && t.getWatcherInfoListCount() > 0
                                        && t.getWatcherInfoListList().stream()
                                                .allMatch(w -> w.getCurProgress() == 0)));
        assertEquals(
                17,
                state.getMOACOEINDFAList().stream()
                        .mapToInt(t -> t.getWatcherInfoListCount())
                        .sum());
        assertEquals(0, state.getBLLJBLMMDCG());
        assertFalse(state.getMKECBPEMKKB());
        assertFalse(state.getJJKHKIJEBBF());

        var packet = new PacketBeyondHandbookDataNotify();
        assertEquals(5579, packet.getOpcode());
        var wire = CodedInputStream.newInstance(packet.getData());
        assertEquals(90, wire.readTag()); // Native task collection at field 11, wire type 2.
        var task = CodedInputStream.newInstance(wire.readByteArray());
        assertEquals(8, task.readTag()); // Native task ID at field 1.
        assertEquals(1, task.readUInt32());
        for (int id : List.of(120000, 120001, 120002)) {
            assertEquals(26, task.readTag()); // Native watcher list at field 3.
            var watcher = CodedInputStream.newInstance(task.readByteArray());
            assertEquals(8, watcher.readTag());
            assertEquals(id, watcher.readUInt32());
            assertTrue(watcher.isAtEnd());
        }
        assertTrue(task.isAtEnd());
    }
}
