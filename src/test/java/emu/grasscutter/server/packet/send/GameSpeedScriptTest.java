package emu.grasscutter.server.packet.send;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.command.commands.WindyCommand;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.WindSeedType1NotifyOuterClass.WindSeedType1Notify;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(ServerResourceFixture.class)
final class GameSpeedScriptTest {
    @ParameterizedTest
    @ValueSource(strings = {"75x", "0.02", "12.345x"})
    void commandParserSendsTheRequestedMultiplier(String argument) throws Exception {
        var packets = new java.util.ArrayList<BasePacket>();
        var target =
                new Player() {
                    @Override
                    public void sendPacket(BasePacket packet) {
                        packets.add(packet);
                    }
                };
        assertEquals(
                0, new WindyCommand().createCommandLine(null, target).execute("speed", argument));
        assertEquals(1, packets.size());
        var packet = packets.getFirst();
        assertEquals(PacketOpcodes.WindSeedType1Notify, packet.getOpcode());
        var chunk = WindSeedType1Notify.parseFrom(packet.getData()).getPayload().toByteArray();
        assertEquals(
                GameSpeedScript.parseMultiplier(argument),
                ByteBuffer.wrap(chunk).order(ByteOrder.LITTLE_ENDIAN).getDouble(126));
    }

    @ParameterizedTest
    @ValueSource(doubles = {.1, .2, .5, .75, 1, 1.5, 2, 3})
    void preservesTheExistingScriptsByteForByte(double speed) {
        assertArrayEquals(
                PacketWindy.loadScript("GameSpeed/speed" + speed),
                GameSpeedScript.forMultiplier(speed));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "0.05x", "0.01x", "0.02", "5x", "10x", "20x", "50x", "75x", "100x", "12.345x", "1X"
            })
    void customAndPresetValuesReachTheActualLuaPayload(String argument) throws Exception {
        double value = GameSpeedScript.parseMultiplier(argument);
        var packet = new PacketWindy(GameSpeedScript.forMultiplier(value));
        assertEquals(PacketOpcodes.WindSeedType1Notify, packet.getOpcode());
        byte[] chunk = WindSeedType1Notify.parseFrom(packet.getData()).getPayload().toByteArray();
        assertEquals(value, ByteBuffer.wrap(chunk).order(ByteOrder.LITTLE_ENDIAN).getDouble(126));
        byte[] original = PacketWindy.loadScript("GameSpeed/speed1.0");
        assertArrayEquals(
                java.util.Arrays.copyOf(original, 126), java.util.Arrays.copyOf(chunk, 126));
        assertArrayEquals(
                java.util.Arrays.copyOfRange(original, 134, original.length),
                java.util.Arrays.copyOfRange(chunk, 134, chunk.length));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1x", "NaN", "Infinity", "1e100x", "1e-1000", "abc", "x"})
    void rejectsValuesThatCannotBeAPositiveClientFloat(String argument) {
        assertThrows(
                IllegalArgumentException.class, () -> GameSpeedScript.parseMultiplier(argument));
    }

    @Test
    void requestedPresetsAreListedAndChunksDoNotShareMutableStorage() {
        assertTrue(
                GameSpeedScript.PRESETS.containsAll(
                        List.of(.01, .02, .05, 5.0, 10.0, 20.0, 50.0, 75.0, 100.0)));
        var slow = GameSpeedScript.forMultiplier(.01);
        GameSpeedScript.forMultiplier(100);
        assertEquals(.01, ByteBuffer.wrap(slow).order(ByteOrder.LITTLE_ENDIAN).getDouble(126));
    }
}
