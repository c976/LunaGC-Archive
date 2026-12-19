# LunaGC-Archive

[English](ReadMe.md) | [简体中文](ReadMe.zh-CN.md) | [繁體中文](ReadMe.zh-TW.md)

The newer version of LunaGC which is based on Grasscutter backup.

For historical version backups, please switch to different [branches](https://github.com/c976/Grasscutter-LunaGC/branches).  

If you intend to fork this repository, please leave the "Copy the `master` branch only" checkbox unchecked.

## Branch Feature Notes

- [LunaGC-4.6.0-Kei-Luna](/../../tree/LunaGC-4.6.0-Kei-Luna) Initial LunaGC version
- [LunaGC-4.7.0-Kei-Luna](/../../tree/LunaGC-4.7.0-Kei-Luna) Initial LunaGC version
- [LunaGC-5.0.0-Kei-Luna](/../../tree/LunaGC-5.0.0-Kei-Luna) Initial LunaGC version
- [LunaGC-5.3.0-Kei-Luna](/../../tree/LunaGC-5.3.0-Kei-Luna) Initial LunaGC version
- [LunaGC-5.4.0-pmagixc](/../../tree/LunaGC-5.4.0-pmagixc) Based on Kei-Luna 5.3 LunaGC
- [HunkyMeow-5.5.0-Melledy](/../../tree/HunkyMeow-5.5.0-Melledy) Secondary development based on Grasscutter 2.6-2.8 (initial version); proto must be placed in for compilation
- [HunkyMeow-5.5.0-Dev-Melledy](/../../tree/HunkyMeow-5.5.0-Dev-Melledy) Later development version of HunkyMeow-5.5.0-Melledy (2025.4.5); proto must be placed in for compilation
- [LunaGC-6.0.0-pmagixc](/../../tree/LunaGC-6.0.0-pmagixc) Based on pmagixc 5.4 LunaGC; only minimal functionality is guaranteed
- [LunaGC-6.1.0-pmagixc](/../../tree/LunaGC-6.1.0-pmagixc) Based on pmagixc 6.0 LunaGC; only minimal functionality is guaranteed
- [LunaGC-6.3.0-LunarCore](/../../tree/LunaGC-6.3.0-LunarCore) Based on pmagixc 6.0 LunaGC; only guaranteed to enter the game
- [LunaGC-6.5.0-kitkat033](/../../tree/LunaGC-6.5.0-kitkat033) Based on pmagixc 6.0 LunaGC; only minimal functionality is guaranteed
- [LunaGC-6.6.0-kitkat033](/../../tree/LunaGC-6.6.0-kitkat033) Based on kitkat033 6.5 LunaGC; only minimal functionality is guaranteed; GC forces all item names in Resources to English
- [LunaGC-6.7.0-capyb2222](/../../tree/LunaGC-6.7.0-capyb2222) Based on kitkat033 6.6 LunaGC
- [LunaGC-6.7.0-girluh](/../../tree/LunaGC-6.7.0-girluh) Based on kitkat033 6.6 LunaGC
- [LunaGC-7.0.0-capyb2222](/../../tree/LunaGC-7.0.0-capyb2222)
  - Based on girluh 6.7 LunaGC,
  - Fixed map region selection, some map features, user avatars and namecards, commission and level reward claiming, and quest acceptance (before 4.2).
  - Resources fixed some abnormal characters, teleport points in new regions 5.4+ (more than girluh: some teleport points in the Wuling Shoal region and Sky Temple UI),
  - Custom UID text rewritten (supports config),
  - Supports accepting some quests via triggers (<4.2),
  - Also added some early GC data
- [LunaGC-7.0.0-girluh](/../../tree/LunaGC-7.0.0-girluh) Based on girluh 6.7 LunaGC; only minimal functionality is guaranteed; Resources fixed missing banner titles and some character abnormalities
- [LunaGC-7.1.0-girluh](/../../tree/LunaGC-7.1.0-girluh) Based on girluh 7.0 LunaGC; only minimal functionality is guaranteed; fixed weapon skins
- [LunaGC-7.1.0-capyb2222](/../../tree/LunaGC-7.1.0-capyb2222)
  - Based on capyb2222 7.0 LunaGC, supports TPS,
  - Opening animation part 2 fixed, but user avatars/namecards and event entry lost (after a certain commit),
  - Level reward claiming broken; boundary limits disabled by default (after using prop unlockmap 1),
  - New characters have infinite stamina; abnormal commission auto-complete bug,
  - Resources added 7.1 new items (English names only)
- [LunaGC-7.1-invoker-bot](/../../tree/LunaGC-7.1-invoker-bot)
  - Based on capyb2222 7.1 LunaGC,
  - New accounts play opening animation part 2 twice; fixed new account quest acceptance flow; new accounts auto-unlock commissions by default,
  - Death has an unrecoverable bug (tested on new account),
  - Fixed some Thousand-Star Realm features (e.g., shop UI), fixed avatars,
  - Map boundary limit restored after second relogin after using prop unlockmap 1; fixed Witch's Garden map,
  - Database crashes relatively easily (teleport stuck, relogin ineffective, only deleting the database and creating a new account solves it; very unstable, e.g., adding many quests can brick the save, disconnect on login),
  - Server RSAKey recreated; using other GC Patch requires modifying the RSA public key (actually still may fail login after changing the key),
  - Web GM backend implemented,
  - Main quest trigger may fail after exiting and relogging.
  - Resources based on kitkat033 base integrated capyb2222 and girluh modified versions
- [AstaPS-7.1.0-MeChen618](/../../tree/AstaPS-7.1.0-MeChen618)
  - AstaPS developed based on girluh 7.1 LunaGC and HunkyMeow; updated to Java21,
  - Fixed map region selection (requires unlockall then teleport to other regions), level reward claiming, commission refresh, exploration dispatch,
  - Fixed opening animation part 1, user avatars/avatar frames/namecards (some unlocked by default), custom UID feature rewritten,
  - Fixed banner announcements, mailbox, tutorials, battle pass, Spiral Abyss basically fixed,
  - Custom UID text rewritten, fixed time switching, added TPS support, achievement system fixed,
  - Fixed abnormal teleport effects in LunaGC 6.0+, added monsters/items/constructs for new regions Nod-Krai and Snezhnaya,
  - Some controllable state objects fixed, Thousand-Star Realm minimally fixed, legend quest list fixed.
  - Team character count limit added, console command style changed.
  - Boundary limit disabled by default (after prop unlockmap 1), 7.1 event list updated,
  - Character HP upgrade issue, giving items cannot specify quantity, some quests cannot be accepted via triggers,
  - Story incorrectly uses trial characters as owned characters, console output issue,
  - Statue status not refreshed after prop unlockmap 1 unlocks map (dialogue still exists),
  - Resources re-dumped with tool, banner title missing not fixed, resource text parsing incorrect,
  - Crystal ore worm pickup item wrong, DB config incompatible with capyb2222,
  - AI-assisted (created 2026.10)
- [LunaGC-7.2.0-capyb2222](/../../tree/LunaGC-7.2.0-capyb2222) Based on capyb2222 7.1 LunaGC
- [AstaPS-7.2.0-MeChen618](/../../tree/AstaPS-7.2.0-MeChen618) Based on MeChen618 7.1 AstaPS; AI-assisted
- [Patch-6.5-kitkat033](/../../tree/Patch-6.5-kitkat033) Based on pmagixc 6.0 Patch; SDK text forced English
- [Patch-7.0-kuma-dayo](/../../tree/Patch-7.0-kuma-dayo) Another rewritten Patch version
- [Patch-7.1-Capyb2222](/../../tree/Patch-7.1-Capyb2222) Based on kitkat033 6.5 Patch; fixed some function issues
- [Patch-7.1-KitsukiDev](/../../tree/Patch-7.1-KitsukiDev) Based on kitkat033 6.5 Patch; fixed some function issues, optimized code, AI-assisted, requires Rust 1.98+
- [Patch-7.1-invoker-bot](/../../tree/Patch-7.1-invoker-bot) Based on Capyb2222 7.1 Patch; fixed some function issues (recommended with invoker-bot's LunaGC)
- [Patch-7.3-capyb2222](/../../tree/Patch-7.3-capyb2222) Based on Capyb2222 7.1 Patch; added FPS limit removal and other features, modified some replaced bytecode
- [Proto-4.6.0-Kei-Luna](/../../tree/Proto-4.6.0-Kei-Luna)
- [Proto-4.7.0-Kei-Luna](/../../tree/Proto-4.7.0-Kei-Luna)
- [Proto-5.0.0-Kei-Luna](/../../tree/Proto-5.0.0-Kei-Luna)
- [Proto-5.3.0-Kei-Luna](/../../tree/Proto-5.3.0-Kei-Luna)
- [Proto-5.8-7.3-kitkat-multiverse](/../../tree/Proto-5.8-7.3-kitkat-multiverse)
- [Proto-6.7-7.2-capyb222](/../../tree/Proto-6.7-7.2-capyb222)
- [Proto-6.7-7.0-kuma-dayo](/../../tree/Proto-6.7-7.0-kuma-dayo)