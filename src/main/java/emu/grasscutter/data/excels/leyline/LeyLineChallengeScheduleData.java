package emu.grasscutter.data.excels.leyline;

import com.google.gson.annotations.SerializedName;
import emu.grasscutter.data.*;
import java.time.*;
import java.time.format.*;
import java.util.*;
import lombok.Getter;

@ResourceType(name = "LeyLineChallengeExcelConfigData.json")
public class LeyLineChallengeScheduleData extends GameResource {
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Getter private int scheduleId;

    @SerializedName(value = "openTime", alternate = "AEJFHOCGHFK")
    private String openTime;

    @SerializedName(value = "closeTime", alternate = "ABOANGKBLMB")
    private String closeTime;

    @Getter
    @SerializedName(value = "disturbanceOutbreakDays", alternate = "DIJKAKEPGPK")
    private int disturbanceOutbreakDays;

    @Getter
    @SerializedName(value = "battlefieldIds", alternate = "DOOBEAIAEHK")
    private List<Integer> battlefieldIds;

    @Getter
    @SerializedName(value = "levelIds", alternate = "HLLHMOIBCAJ")
    private List<Integer> levelIds;

    private transient LocalDateTime openDate;
    private transient LocalDateTime closeDate;

    @Override
    public int getId() {
        return this.scheduleId;
    }

    @Override
    public void onLoad() {
        this.openDate = parseTime(this.openTime);
        this.closeDate = parseTime(this.closeTime);
    }

    public boolean hasTimes() {
        return this.openDate != null && this.closeDate != null;
    }

    public Date getOpenTime(ZoneId zone) {
        return Date.from(this.openDate.atZone(zone).toInstant());
    }

    public Date getCloseTime(ZoneId zone) {
        return Date.from(this.closeDate.atZone(zone).toInstant());
    }

    private static LocalDateTime parseTime(String text) {
        if (text == null || text.isBlank()) return null;
        try {
            return LocalDateTime.parse(text, TIME_FORMAT);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
