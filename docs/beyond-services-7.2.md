# Beyond hall, profile and avatar support in 7.2

The map's random-public-hall button previously sent an unhandled request and timed out.
Request 4639 now returns 20436 and uses the ordinary scene-transfer pipeline to enter a
loaded public hall from `BeyondHallExcelConfigData`. With the tested resource pack this
is theme 1011, scene 2811, at its transfer point `(456, 537, 652)`.

The Paimon-menu return action (26403 -> 26408) restores the saved overworld scene,
position and rotation. Players who entered using an older server fall back to scene 3's
configured spawn. Failed or repeated transfers return errors with the request sequence.
This is a local hall implementation; it does not provide cross-server matchmaking.

## Profile and character changes

- Beyond portrait selection has its own persisted field, independent of the Teyvat
  portrait. Request 23195 reads picture ID at field 3; response 5467 uses field 11.
  Notify 3237 carries the current Beyond picture at field 1.
- Social/profile queries project the actual local player's nickname, signature,
  namecard, appearance and presence instead of fabricated profile data.
- Character confirmation (29229 -> 26780) validates ownership and saves the Beyond
  character preference. A temporary hall team is restored when leaving the hall.
- Mannequins 10000117/10000118 receive their resource-defined starter clothing and
  makeup. Saved costume data is persisted on the avatar and synchronized at login
  and scene entry. Saving (25756 -> 9319) checks ownership, body type and UI slot
  category, including accessories. Burstless avatars no longer dereference absent
  elemental-burst energy data while initializing the scene or tower.
- Guide notify 5579 initializes the ten active resource tasks and their seventeen
  watchers. Task progression and reward claiming are not implemented.

The ordinary portrait/frame repairs remain documented in
[appearance-snezhnaya-7.2.md](appearance-snezhnaya-7.2.md).

## Hall pages and templates

Login sends the hall archive/theme data (23964), the separate unlocked-theme list
(26451, packed uint32 field 2) and the guide state. Hall entry also sends current
scene/theme data (28329) and public-hall instance initialization (20764).
The instance identifies the actual host and present players, with a stable local
identifier `(hostUid << 32) | sceneId`. This identifier is not a private archive ID.

The unlocked-theme list supplies the eleven private base themes used by the template
picker. Archive data alone did not populate that client-side list. The current-hall
instance adds host, members and public-access metadata to address placeholder pages.
Unresolved fields remain unset; final page rendering needs client verification.

Private-hall creation, template-content import and editor saves still lack an archive
backend. Their handlers return explicit errors rather than claiming an archive exists.
Photo upload also lacks a storage backend and returns an explicit error.

## Protocol evidence and checks

Schemas and semantic aliases use the author's pinned
[7.2 protocol](https://github.com/MeChen618/Snezhnaya-GI/blob/fec14529d66be43d2e1eea5f0cb110d9d20668ae/assets/proto/7.2.0/all.proto)
and
[command IDs](https://github.com/MeChen618/Snezhnaya-GI/blob/fec14529d66be43d2e1eea5f0cb110d9d20668ae/assets/proto/7.2.0/cmdid.csv).
Captured user actions identify the affected requests. Selected fields and command
registrations were independently checked against cached Windows CN 7.2 native code:

- Executable SHA-256: `8b014f64b5dc12fbc476e0c362b053abfdd7a1378cd282e4ad81057621dbd6b5`.
- Global metadata SHA-256: `45dc7a44dc9fc187146c52f6c33de57e2d1c1dcfec57f8736431553460f6ef2a`.

No cached addresses were invoked in a running client. The Beyond analysis did not
have original startup metadata and does not claim complete generic recovery or an
independent reconstruction of every dependency. Obfuscated names are retained when
their meaning is unresolved. Temporary request capture is excluded from the server.

Tests cover wire fields and response sequences, independent portrait persistence,
return destinations, team restoration, starter outfits and outfit validation,
burstless avatar energy, resource guide tasks, theme unlocks and hall instances.
Client checks should exercise entry/return, character confirmation, outfit save and
relogin, guide pages, current-hall metadata and the base-template picker.
