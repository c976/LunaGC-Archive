package emu.grasscutter.game.activity.leylinechallenge;

import com.google.protobuf.CodedInputStream;
import java.io.IOException;
import java.util.List;

/**
 * 7.2.0 LeyLineChallengeSetRoundTeamReq (GDOHIHDCLIO, CmdId 21181):
 *   bool EEEEIMKFKCL = 5;
 *   repeated uint32 NKMEBMGFMLO = 6;
 *   CGIFNLOOHCA EIODHKFEMGO = 12; // optional on high difficulties (4-6)
 *   uint32 KDBLHFFGAJL = 13;      // 1-based round index (1..3)
 */
public record StygianRoundRequest(int round, List<Integer> avatars, boolean hasTeam) {
    public static StygianRoundRequest parse(byte[] payload) throws IOException {
        var in = CodedInputStream.newInstance(payload);
        int round = 0;
        List<Integer> avatars = List.of();
        boolean teamSeen = false;
        for (int tag; (tag = in.readTag()) != 0; ) {
            if (tag == 104) { // field 13, varint
                round = in.readUInt32();
            } else if (tag == 98) { // field 12, length-delimited CGIFNLOOHCA
                if (teamSeen) throw new IOException("Duplicate team");
                teamSeen = true;
                avatars = StygianProtocol.parseTeam(in.readByteArray());
                if (avatars.isEmpty()) throw new IOException("Empty explicit team");
            } else {
                in.skipField(tag);
            }
        }
        if (round < 1 || round > 3) {
            throw new IOException("Invalid round: " + round);
        }
        return new StygianRoundRequest(round, avatars, teamSeen);
    }
}
