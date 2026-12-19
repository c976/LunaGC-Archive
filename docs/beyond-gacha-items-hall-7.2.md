# Beyond gacha previews and item grants in 7.2

## Give all Beyond items

```text
/give beyond
/give beyond -n 9999
/give beyond @1099 -n 9999
```

The existing `player.give` / `player.give.others` permissions and target syntax apply.
The default amount is one. Quantities affect stackable materials and currencies;
costumes and other unlocks are unique ownership records. Repeated grants retain the
first obtain time. Capacity limits and rejected ordinary-inventory additions are
reported in the command result.

The catalog reads `BydMaterialExcelConfigData`, related virtual currencies and related
ordinary materials. The tested resource pack provides 1,843 definitions: 1,828 Beyond
materials, twelve currencies and three ordinary materials/selection boxes. Editor-only
UGC temporary avatars and buffs are not inventory items and are excluded.

Resource `useOnGain` operations unlock costumes, suits, drawings, poses, emojis,
transfer effects and themes in persisted `BeyondInventoryState`. Other materials,
trial cards and boxes retain quantities; their manual use effects are not all
implemented. Login and grants synchronize the separate inventory through notify 6288.
The tested catalog yields 854 costumes, 256 suits, 411 drawings, 123 poses, 86 emojis,
ten transfer effects and eleven themes, deduplicated by ID. Granted costumes can be
saved through the validated mannequin outfit path.

## Gacha display

Query 25984 -> 8892 now returns the actual local preview tables, and login sends brief
notify 8149. The tested tables contain nineteen previews: one standard drawing pool
and eighteen costume pools. Generic test previews 998/999 are excluded.

Categories are `1000=STANDARD` and `2000=COSTUME`, using resource tickets 233/234.
Preview ID occupies field 1691, which the client uses to resolve display assets.
Schedule IDs equal preview IDs, with a local permanent display interval from
2020-01-01 to 2038-01-19. This is a local display schedule, not an official rotation.

Actual draws are not implemented: a valid displayed pool returns
`RET_NOT_FOUND_CONFIG`; invalid schedules and verification codes return their specific
errors. These failures do not debit currency or grant rewards. Complete probabilities,
pity and reward configuration are still required for an actual drawing backend.

## Validation

Tests cover quantity boundaries, repeated ownership, serialization, outfit body/slot
checks, native wire tags, pool categories/tickets, failure without inventory mutation,
and hall theme/instance initialization. The earlier combined local test build also
verified these resource counts by loading its final JAR in a fresh JVM.

The schema source and evidence limits are described in
[beyond-services-7.2.md](beyond-services-7.2.md). The independent inventory audit covered
27 fields across its main message and six ownership records; five related command IDs
were checked against native registrations. These checks do not establish every
dependency's semantics or final client rendering.

For client verification, inspect the gacha previews and base templates, grant items,
save an outfit, then relog to check ownership and appearance persistence. Private hall
creation, template import and actual drawing remain outside the implemented backend.

## Running the resource audits

The tests that assert exact 7.2 catalog contents (19 gacha previews, ten handbook
entries, the full item grant and eleven hall themes) carry JUnit's `integration`
tag. They require the complete matching game resources under the configured
`folderStructure.resources` directory, including the Beyond tables, regular
material/scene tables and mannequin BinOutput files. `ServerResourceFixture` only
creates empty startup directories; it does not supply those tables.

A fresh checkout can run the resource-independent checks with
`./gradlew -PexcludeTags=integration -PskipHandbook=1 test`.
With the matching pack installed, run the audits explicitly with
`./gradlew -PskipHandbook=1 test --tests '*Beyond*'` (without the exclusion).
These resource audits and a real client session are separate validation steps.
