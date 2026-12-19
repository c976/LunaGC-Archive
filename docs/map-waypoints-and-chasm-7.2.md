# Waypoint visibility and Chasm map fog in 7.2

Activated scene points and map visibility are separate client states. Snapshots now add unhide entries for known activated points, and ordinary activation plus the existing waypoints/unlock commands send the same immediate update. Quest hide flags, force-locked points and native Never visibility retain precedence. Reading a snapshot does not activate unvisited points or grant rewards.

The reported examples include Mt. Laixin points 959/960/966, Dunan Hollow 1770/1771/1772 and Simulanka scene 100 points 11/17. The repair is keyed by scene and point, so similarly numbered points in different scenes do not interfere.

A pinned 7.2 resource supplement supplies scene 3 point 2391 when an older resource pack lacks it. Existing pack definitions win, all three point indexes stay consistent, and object position remains distinct from teleport destination. The supplement includes its source URL and SHA-256.

The underground Chasm uses MistOpen masks whose enabled state means fog is present. Its exploration quests clear those masks with state zero. Map unlock commands now persist false for masks attached to activated, non-force-locked native waypoints and immediately send the area-state notification. Quest overrides and unrelated terrain variants are preserved; automatic reveal for old saves applies only in free exploration with questing disabled.

The existing barrier-off command also refreshes the current scene's allowed-region snapshot, including non-Teyvat scenes. Command names, arguments, string literals and language files remain unchanged.

Tests cover snapshot/immediate visibility, old saves, quest hiding and locking, scene separation, Never points, supplemental resource precedence/indexes, Chasm masks and boundary refresh. Client rendering of every reported region has not been independently verified.
