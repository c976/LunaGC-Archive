# Teapot scene and layout fixes for 7.2

Voluntary teapot exit sent both a home-quit notification and a new scene transition. The native home-quit handler changes the scene manager state; repeating it during a client-initiated transfer left the client waiting before EnterSceneReadyReq. Voluntary exit now uses the scene transition alone, while a host kicking a guest retains its forced-quit notification. Owner departures do not send an "other player left" notification to the owner. Returning to the overworld no longer reruns home login initialization.

Both HomeWorld player-entry overloads reserve peer 1 for the owner and allocate guest slots from 2. Peer and host notifications use the world's host peer ID.

Furniture sent by the client was ignored because the deployed list was declared at placeholder field 20000. Scene and block layout snapshots now retain unmodeled protobuf fields through BSON persistence, preserving block placement metadata and born rotation. Save requests are restricted to the owner and current home scene, and accepted layouts are saved before optional event/map refreshes. House map markers prefer the deployed furniture GUID and fall back to the separate main-house record for older saves.

Scene initialization supplies the home basic information and current layout immediately. Initial display no longer depends on entering edit mode. Home scene notifications carry the entering reason, previous scene/position on exit, and the encoded zero-valued loading fields. Pathfinding and navigation replies echo their request sequences.

The existing unlock commands now unlock blocks of already-owned realms at the minimum resource-defined trust level. Furniture, claimed rewards and higher trust levels/experience are retained. No additional realm ownership is granted.

## Protocol evidence

The target is Windows 7.2.0, not the old protocol placeholders. Changed source schemas are regenerated with protoc 4.36.2.

| Message / field | Native field | Evidence |
| --- | --- | --- |
| HomeBasicInfo.cur_module_id / home_owner_uid | 3 / 13 | Native 7.2 protocol records |
| PlayerHomeCompInfo.unlocked_module_id_list / levelup_reward_got_level_list | 2 / 15 | Native 7.2 protocol records |
| HomeBlockArrangementInfo.deploy_furniure_list | 1 | Native MOIHGJMBFHO collection codec/reader, plus a client save containing teleporter 373501 and house 375103 |
| HomeBlockArrangementInfo.persistent_furniture_list | 9 | Native IIGNNGKLLGI codec/reader; semantic name is a structural inference from the existing model |
| HomeSceneArrangementInfo.block_place_pos_list | 1093 | Native GHCAFKFLHGM / HKLGEDECLGC child pos=1, rot=2, block_id=3 |
| HomeUpdateArrangementInfoRsp.retcode | 9 | Native 7.2 response schema |
| PlayerEnterSceneNotify.prev_scene_id / dungeon difficulty | 5 / 941 | Native 7.2 schema and scalar transforms |
| HomeSceneInitFinishReq | opcode 28172 | Native command registry |

Other unresolved fields retain their current identity. In particular, no new semantic assignment is made for the two native position vectors in HomeMarkPointSceneData.

## Validation

Regression tests use independently encoded native wire fields and Morphia's BSON codec without accessing player data. They cover owner/guest peer allocation, layout reload, unknown fields, born rotation, marker deduplication, stale save rejection, trust/block unlocks and navigation response sequences.

The complete local implementation was playtested on the 7.2 client: furniture survives re-entry, house/teleporter icons appear, initial furniture renders immediately, and a voluntary overworld waypoint exit completes Ready → Init → Done → Post. Guest kicking is not separately client-tested.
