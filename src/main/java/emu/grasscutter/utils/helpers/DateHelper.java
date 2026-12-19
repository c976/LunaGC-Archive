package emu.grasscutter.utils.helpers;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;

import emu.grasscutter.Grasscutter;
import java.time.*;
import java.util.*;

public interface DateHelper {
    int GAME_DAY_START_HOUR = 4;

    static Date onlyYearMonthDay(Date now) {
        var calendar = Calendar.getInstance();
        calendar.setTime(now);
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTime();
    }

    static int getUnixTime(Date localDateTime) {
        return (int) (localDateTime.getTime() / 1000L);
    }

    static Date getGameDayStart(Date time, ZoneId zone) {
        var local = time.toInstant().atZone(zone);
        var dayStart = local.toLocalDate().atTime(GAME_DAY_START_HOUR, 0).atZone(zone);
        if (dayStart.isAfter(local)) dayStart = dayStart.minusDays(1);
        return Date.from(dayStart.toInstant());
    }

    static ZoneId getScheduleZone() {
        var name = GAME_OPTIONS.scheduleTimeZone;
        if (name == null || name.isBlank()) return ZoneId.systemDefault();
        try {
            return ZoneId.of(name);
        } catch (DateTimeException e) {
            Grasscutter.getLogger()
                    .error(
                            "game.scheduleTimeZone {} is not a valid time zone, using {} instead.",
                            name,
                            ZoneId.systemDefault());
            return ZoneId.systemDefault();
        }
    }
}
