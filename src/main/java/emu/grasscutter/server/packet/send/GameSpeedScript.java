package emu.grasscutter.server.packet.send;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/** The existing Lua 5.3 timeScale script, with its single double constant set at runtime. */
public final class GameSpeedScript {
    public static final List<Double> PRESETS =
            List.of(
                    0.01, 0.02, 0.05, 0.1, 0.2, 0.5, 0.75, 1.0, 1.5, 2.0, 3.0, 5.0, 10.0, 20.0,
                    50.0, 75.0, 100.0);
    private static final int NUMBER_OFFSET = 126;
    private static final byte[] TEMPLATE = template();

    private GameSpeedScript() {}

    private static byte[] template() {
        byte[] chunk = PacketWindy.loadScript("GameSpeed/speed1.0");
        try {
            var hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(chunk));
            if (!hash.equals("4062814d7fa70e0d1f2481cb577f3aaa08a100ee00180249f9b301aa1f197d2b"))
                throw new IllegalStateException(
                        "The GameSpeed Lua template changed; recheck its number constant");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        return chunk;
    }

    public static double parseMultiplier(String text) {
        String value = text.strip();
        if (value.endsWith("x") || value.endsWith("X") || value.endsWith("×"))
            value = value.substring(0, value.length() - 1).strip();
        double multiplier = Double.parseDouble(value);
        validate(multiplier);
        return multiplier;
    }

    private static void validate(double multiplier) {
        float clientValue = (float) multiplier;
        if (!Double.isFinite(multiplier) || !Float.isFinite(clientValue) || clientValue <= 0)
            throw new IllegalArgumentException("Speed must be a positive finite client time scale");
    }

    public static byte[] forMultiplier(double multiplier) {
        validate(multiplier);
        byte[] chunk = TEMPLATE.clone();
        ByteBuffer.wrap(chunk).order(ByteOrder.LITTLE_ENDIAN).putDouble(NUMBER_OFFSET, multiplier);
        return chunk;
    }
}
