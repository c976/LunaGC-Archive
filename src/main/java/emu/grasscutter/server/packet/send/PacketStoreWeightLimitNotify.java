package emu.grasscutter.server.packet.send;

import static emu.grasscutter.config.Configuration.INVENTORY_LIMITS;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.StoreTypeOuterClass.StoreType;
import emu.grasscutter.net.proto.StoreWeightLimitNotifyOuterClass.StoreWeightLimitNotify;

/** Sends all six 7.2 category limits instead of obsolete fields parked above 20000. */
public class PacketStoreWeightLimitNotify extends BasePacket {

    public PacketStoreWeightLimitNotify() {
        super(PacketOpcodes.StoreWeightLimitNotify);

        int all = Math.max(1, INVENTORY_LIMITS.all);

        StoreWeightLimitNotify p =
                StoreWeightLimitNotify.newBuilder()
                        .setStoreType(StoreType.StoreType_STORE_PACK)
                        .setWeightLimit(all)
                        // Until the per-category native names are resolved, advertise the shared
                        // overall cap; individual server tabs still enforce their configured caps.
                        .setPHDOBIIMHLB(all)
                        .setADCHFHMCOJG(all)
                        .setNAEDDJBKCFC(all)
                        .setDECHDEGPBOE(all)
                        .setCKHIAGMBNCC(all)
                        .setGGGJAGOKMCI(all)
                        .build();

        this.setData(p);
    }
}
