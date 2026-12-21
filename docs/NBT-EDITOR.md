# Bedrock NBT: inspect, preview, edit a copy

This preview reads fixed little-endian **disk** NBT, not Java Edition or network VarInt NBT. A root in `level.dat` must have an exact little-endian eight-byte envelope (storage version, payload length). Player records must contain exactly one named compound. Compound lists and successive block-entity compounds are distinct layouts. The map engine can read one NBT root at an offset in a palette without treating the remaining payload as NBT.

## What the editor can change

- **Level metadata:** Only existing, unambiguous `LevelName` (1–96 noncontrol UTF-16 units, valid UTF-8), `Difficulty` (Int 0–3) or `GameType` (Int 0–2) in the root compound. The tested write profile requires envelope **8 or 10** with the same Int `StorageVersion` (all other versions read-only); this is not certification for a specific game release. A rename also updates an existing `levelname.txt` in that same private transaction.
- **Players:** Looks for the actual `~local_player` and conservative ASCII `player_server_…` keys. Never queries online profiles. Inspect actual Inventory, Armor, Offhand and EnderChestInventory. Missing/empty item entries are not synthesized. Player writes require exactly schema **10**. Only supported inventory/ender chest count fields (Byte) can change. Stone, cobblestone, sand, gravel and dirt permit 1–64; for other existing namespaced items only reductions from a count already in the range 1–64 are allowed. No item/identifier replacement, filling absent slots or guessing a custom item's stack limit.
- **Enchantments:** For a single recognized vanilla tool/armor with a unique existing Unbreaking (Bedrock short ID 17), lower an existing Short level 2–3 to a positive lower level. A duplicate enchant ID or uncertain representation is read-only. No new enchant or gear is manufactured. Other enchantments, damage and arbitrary metadata can be inspected.
- **Other saved data:** Actual actorprefix records and saved chunk block-entity compounds are read-only. Inspect stored coordinates, typed NBT, and existing Items for recognized chest, trapped chest, barrel and shulker box records. No live entity or structure inference. The browser limits scans to 80,000 keys, 32 MiB of matching record data and 96 selectable records and reports truncation/skipped records. Map coverage is separate.
- Reads typed tags 1 through 12; arrays summarize the element count without allocating element objects. Safeguards: 8 MiB per root, 65,536 nodes, depth 48. Unfamiliar named fields with known tag encoding remain byte-for-byte untouched. Duplicate names disable writes anywhere in the record. Unknown wire IDs, malformed lengths, invalid UTF-8, trailing fragments or ambiguous paths do **not** authorize conversion. Unknown data in the working copy stays intact.

## How changes are saved

Preview a small allowlisted field and inspect before/after. The editor binds its proposal to the full original bytes and, for a player, the exact record key. It patches only that field payload (plus the length in a resized level.dat). It re-parses the result. A stale preview refuses to save rather than applying to changed data. WorldStore makes a separate hash-verified staged generation; only that generation receives a synced file write or an engine-verified LevelDB WriteBatch. The library checks the result before switching its active generation. Undo or restore acts on the private copy; use Export to create a new .mcworld. The app never opens the game’s active database.

## Tests and limits

`BedrockNbtTest` supplies independently encoded little-endian vectors, including custom fields, a noncanonical NaN, signed integer cases, truncated/malformed data, read-only containers, unknown format and single-leaf edits. `tools/nbt-interop/VerifyEdit.kt` exercises the production storage transaction on a world **authored for testing** by `tools/interop`. The reference database is created/read by a separate C++ Bedrock LevelDB implementation. A successful parser/fixture/LevelDB roundtrip does not verify Minecraft 26.71, marketplace/encrypted worlds, actual game import or physical Android performance. No proprietary game assets or private world data are bundled.

Host reproduction after generating the authored fixture and native reference as described in `tools/interop`:

```sh
GRADLE_HOME=/path/to/gradle-8.11.1 bash tools/nbt-interop/test-host.sh \
    /path/to/generated-fixture /path/to/reference
```

A third optional argument can name an **authorized, offline test-template directory** for metadata-only rename, export/reopen, rollback and source hash comparison. Use a public or expressly provided test template, never a live database or a user's private world for distribution. Production level.dat editing does not rewrite any database file; unknown storage engines are not thereby certified.
