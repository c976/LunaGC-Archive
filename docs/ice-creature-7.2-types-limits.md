# 7.2 Ice Creature types and server limits

The resource pack's Ice Creature tables still use the 7.1 baseline: its type table has
33 rows and omits the two new 7.2 wheel entries. Its Gadget table and gadget configs
also omit their entities. Unlocking only the old table therefore cannot offer the
new entries, and adding only unlock IDs would leave placement without entity data.

The JAR supplies missing definitions from the full 7.2 resources:

| Creature | Type | Gadget | Material cost | Cap in areas 55–59 | Cap in areas 60–61 |
| --- | --- | --- | --- | --- | --- |
| 荧光灯晶 | 6 | 73154002 | 25 | 3 | 5 |
| 矿镐 | 7 | 73151004 | 25 | 3 | 3 |

`IceCreatureResources` fills absent type and area rows and supplies both Gadget rows
and their ability/combat/global-value configs after the external resources load.
Existing resource definitions, including a zero cost or zero cap, take precedence.
The supplement is packaged at
`src/main/resources/emu/grasscutter/game/icecreature/7.2-supplement.json`.
No local resource-file edits are required. The existing wheel notification and
selection handler now include and accept the two additional gadgets.

The parser accepts both resource versions:

| Meaning | 7.1 field | 7.2 field |
| --- | --- | --- |
| Build material cost | EIJNPJAALDL | INIAMHDFIDE |
| Creature type in area/skin rows | AFLDPGPHHJN | JLLJNEOBNGP |
| Level-1 area | HEENPDGJJFI | areaId |

## Raising server limits

Set `server.game.gameOptions.iceCreature` in `config.json`:

```json
{
  "areaLimitOverride": 2147483647,
  "unlimitedMaterial": true
}
```

`areaLimitOverride` replaces the per-player, per-type limit in every known build
area for all known Ice Creature types. Its highest positive Java `int` value is
2,147,483,647. Unknown types and areas do not gain a valid cap. Zero or a negative
override uses the resource table's `maxNum` instead. The default override is zero.

`unlimitedMaterial` keeps the published `SGV_SnezhnayaBuildResource` balance full,
so standing creatures no longer exhaust the material budget. It retains the normal
finite balance (400 in these resources); sending infinity or a huge float would
unnecessarily risk client number conversions. Creature records still retain their
normal costs, so disabling this option restores accounting for existing creatures.
The default is false. Restart the server after changing its configuration.

The server reads `maxNum` from `IceCreatureAreaExcelConfigData` and the total budget
from `CONST_VALUE_SNEZHNAYA_ICE_CREATURE_MATERIAL_LIMIT`. The former is a limit per
type in a level-1 area, rather than a shared count for every type in that area.

These options change server acceptance and material synchronization. They do not
rewrite the client's bundled area table or its UI. The implemented 7.2 wheel
notification sends gadget unlocks and type selections, with no area-cap override.
Client-requested replacement GUIDs are still honored. If the client stops a build
locally or requests automatic replacement at its own cap, increasing only the
server cap cannot guarantee more standing creatures through the normal UI; that
client behavior needs in-game verification and may require a client change.

## Data provenance

The supplement selects only types 6/7, their 14 area rows and two base gadget
definitions from the local full 7.2 release dump. Gadget combat `hp` is normalized
to the server model's `HP`; other data is retained as supplied.

| Source | SHA-256 |
| --- | --- |
| IceCreatureExcelConfigData.json | ca4a5600c2746936f1e540beef726722b8e7cbdcfa2d8fbece4070187279c023 |
| IceCreatureAreaExcelConfigData.json | 2db0f4b45306ad03386e593820d3ba9388c3949a0eb8f44fe2aaba229737bb3f |
| GadgetExcelConfigData.json | 5debe3c457b0fddc5264620aff1a9585cb19f24408a7f1974291244415ee1411 |
| BinOutput/Gadget/12219692943694244509.json | 061fecf8af60914249fb0ff1b531ffacaa184b705eb95545c5258a03e5d146d1 |

## Client checks

Regression tests cover the 7.2 data, preserved overrides, both entity constructors
and maximum limits. An earlier fresh-JVM audit of the combined local test JAR
and installed resource pack verified 12 wheel types,
18 unlocked gadgets, all 245 combinations of 35 types and seven areas at the
maximum server cap, a full finite material balance, and full 7.2 table parsing.

After restarting the test JAR and logging back in, verify both new entries appear,
select and place each, then relog to check restoration. Test placement beyond the
old cap in one area and watch whether the client blocks or replaces an old gadget.
Automated checks cover resource compatibility, missing definitions, selection,
maximum server caps and material accounting; they do not establish the client UI
result or a practical capacity of billions of live entities.
