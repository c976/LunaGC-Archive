package emu.grasscutter.game.beyond;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.net.proto.BeyondGachaInfo._BeyondGachaInfo;
import emu.grasscutter.net.proto.BeyondGachaTypeStateOuterClass.BeyondGachaTypeState;
import emu.grasscutter.net.proto.GetBeyondGachaInfoRsp._GetBeyondGachaInfoRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Local permanent banner display. Official rotation, draw weights and guarantees are separate. */
public final class BeyondGachaCatalog {
    private BeyondGachaCatalog() {}

    public static final int STANDARD = 1000;
    public static final int COSTUME = 2000;
    public static final int VERIFY_CODE = 7201;

    private static final class Banners {
        static final List<_BeyondGachaInfo> DATA = load();

        private static List<_BeyondGachaInfo> load() {
            try {
                var base =
                        BeyondItemCatalog.table("BeyondGachaBaseExcelConfigData.json")
                                .get(0)
                                .getAsJsonObject();
                int standardTicket = base.getAsJsonArray("GFMFCKMNALG").get(0).getAsInt();
                int costumeTicket = base.getAsJsonArray("GEAMDNNJHEK").get(0).getAsInt();
                var result = new ArrayList<_BeyondGachaInfo>();
                for (var element :
                        BeyondItemCatalog.table("BeyondGachaPreviewExcelConfigData.json")) {
                    var row = element.getAsJsonObject();
                    int previewId = row.get("previewId").getAsInt();
                    // 998/999 are generic test previews, not a resource-backed costume banner.
                    boolean standard = previewId == 1;
                    if (!standard
                            && (!row.has("suitId")
                                    || !BeyondItemCatalog.data()
                                            .suits()
                                            .containsKey(row.get("suitId").getAsInt()))) continue;
                    result.add(
                            _BeyondGachaInfo.newBuilder()
                                    .setScheduleId(previewId)
                                    .setBeyondGachaType(standard ? STANDARD : COSTUME)
                                    // Native JDCCOKNJJLD looks this field up in the preview table.
                                    .setNPGMIFEJBGC(previewId)
                                    .setBeginTime(1577836800)
                                    .setEndTime(Integer.MAX_VALUE)
                                    .setCostItemId(standard ? standardTicket : costumeTicket)
                                    .setMPAKKMCJCFM(1)
                                    .build());
                }
                result.sort(java.util.Comparator.comparingInt(_BeyondGachaInfo::getScheduleId));
                return List.copyOf(result);
            } catch (IOException | RuntimeException error) {
                Grasscutter.getLogger().error("Cannot load Beyond banner previews", error);
                return List.of();
            }
        }
    }

    public static List<_BeyondGachaInfo> banners() {
        return Banners.DATA;
    }

    public static _GetBeyondGachaInfoRsp info() {
        var list = banners();
        if (list.isEmpty())
            return _GetBeyondGachaInfoRsp.newBuilder()
                    .setRetcode(Retcode.RET_BEYOND_GACHA_SCHEDULE_INVALID_VALUE)
                    .build();
        return _GetBeyondGachaInfoRsp.newBuilder()
                .setVerifyCode(VERIFY_CODE)
                .setGachaTypeState(BeyondGachaTypeState.newBuilder().setBeyondGachaType(STANDARD))
                .addAllBeyondGachaInfoList(list)
                .build();
    }
}
