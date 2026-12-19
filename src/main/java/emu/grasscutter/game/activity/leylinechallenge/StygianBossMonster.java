package emu.grasscutter.game.activity.leylinechallenge;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.proto.SceneEntityInfoOuterClass.SceneEntityInfo;
import java.util.LinkedHashSet;
import java.util.List;

/** Stygian Onslaught encounter boss with forced top health bar and verified 7.2 tuning. */
public final class StygianBossMonster extends EntityMonster {
    private final int extraAiConfigId;
    private final List<Integer> extraAffixIds;

    public StygianBossMonster(
            Scene scene, MonsterData data, Position pos, Position rot, int level) {
        this(scene, data, pos, rot, level, null);
    }

    public StygianBossMonster(
            Scene scene,
            MonsterData data,
            Position pos,
            Position rot,
            int level,
            LeyLineChallengeData.BossConfig config) {
        super(scene, data, pos, rot, level);
        if (config != null) {
            if (config.poseId() > 0) {
                this.setPoseId(config.poseId());
            }
            this.extraAiConfigId = config.aiConfigId();
            this.extraAffixIds = config.affixIds() == null ? List.of() : config.affixIds();
            // Scale MAX_HP / CUR_HP only; keep BASE_HP at raw level growth (matches 7.2 server).
            if (config.hpMultiplier() > 0f && config.hpMultiplier() != 1.0f) {
                float scaledMaxHp =
                        this.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP)
                                * config.hpMultiplier();
                this.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, scaledMaxHp);
                this.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, scaledMaxHp);
            }
            if (config.attackMultiplier() > 0f && config.attackMultiplier() != 1.0f) {
                float scaledAtk =
                        this.getFightProperty(FightProperty.FIGHT_PROP_CUR_ATTACK)
                                * config.attackMultiplier();
                this.setFightProperty(FightProperty.FIGHT_PROP_CUR_ATTACK, scaledAtk);
            }
        } else {
            this.extraAiConfigId = -1;
            this.extraAffixIds = List.of();
        }
        applyExtraAffixAbilities();
    }

    private void applyExtraAffixAbilities() {
        if (extraAffixIds == null
                || extraAffixIds.isEmpty()
                || this.getWorld() == null
                || this.getWorld().getHost() == null) return;
        var baseAffixes = this.getMonsterData() != null ? this.getMonsterData().getAffix() : null;
        var abilityManager = this.getWorld().getHost().getAbilityManager();
        if (abilityManager == null) return;
        for (int affixId : extraAffixIds) {
            if (baseAffixes != null && baseAffixes.contains(affixId)) continue;
            var affix = GameData.getMonsterAffixDataMap().get(affixId);
            if (affix == null || affix.getAbilityName() == null) continue;
            for (var name : affix.getAbilityName()) {
                var abilityData = GameData.getAbilityData(name);
                if (abilityData != null) {
                    abilityManager.addAbilityToEntity(this, abilityData);
                }
            }
        }
    }

    @Override
    public void initAbilities() {
        super.initAbilities();
        applyExtraAffixAbilities();
    }

    @Override
    public SceneEntityInfo toProto() {
        var info = withBossBar(super.toProto());
        if (extraAiConfigId <= 0 && (extraAffixIds == null || extraAffixIds.isEmpty())) {
            return info;
        }
        var monsterBuilder = info.getMonster().toBuilder();
        if (extraAiConfigId > 0) {
            monsterBuilder.setAiConfigId(extraAiConfigId);
        }
        if (extraAffixIds != null && !extraAffixIds.isEmpty()) {
            var merged = new LinkedHashSet<Integer>(monsterBuilder.getAffixListList());
            merged.addAll(extraAffixIds);
            monsterBuilder.clearAffixList().addAllAffixList(merged);
        }
        return info.toBuilder().setMonster(monsterBuilder).build();
    }

    public static SceneEntityInfo withBossBar(SceneEntityInfo info) {
        return info.toBuilder()
                .setMonster(info.getMonster().toBuilder().setIsElite(true))
                .build();
    }
}
