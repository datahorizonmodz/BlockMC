# Bedrock engine (0.0.1)

The map is a reader of an imported, private generation. It is not a seed map, a
world generator, a network map or a live connection to the game. Source paths
are under `app/src/main/java/io/github/datahorizonmodz/blockmc/engine`.
The Android implementation is Kotlin/JVM using Android's built-in DEFLATE
implementation: no bundled JNI/ABI dependency. The optional C++ tool in
`tools/interop` runs on the developer's host, never in the app.

## Record view and consistency

`BedrockDb.open()` opens each input file read-only. It follows CURRENT to the
active manifest, validates the bytewise comparator, applies table additions and
deletions, reads only active .ldb/.sst files, then replays eligible write-ahead
logs. Key comparison preserves every byte. Versions are resolved by their
56-bit sequence number and tombstones suppress older live values. Checksums
are verified for logical log fragments and table blocks. Supported physical
table compression: none, zlib and raw zlib (Bedrock). Unknown formats and
unfinished fragments fail closed, not by recovery/compaction/open-with-create.

One index slot per logical key; SST values are located by block/offset rather
than retained as world-sized byte arrays. The block cache is shared
within the DB handle (at most 64 decompressed blocks or 2 MiB total). Index
limits are 160,000 distinct keys, 10 MiB key bytes, 24 MiB current WAL value
bytes and 12 MiB per logical physical block/record. Larger/unsupported
databases are refused with a reason, not reported as successfully mapped.
Index build may still take time on large worlds; it is not an on-device
performance benchmark. No Android native binary is required for this path.

The edit path is distinct: the storage transaction first provides a private
staged clone and backup. Only an existing eligible player key in that staged
world can receive a compare-and-set update. Recognized NBT edits are validated
by the editor first. A single physical write batch is appended to a supported
current WAL with a fresh sequence number; the file is synced, the descriptor
is reopened and the exact changed value is read back. If the log state is
ambiguous, editing is refused. Other keys, tables, unknown fields and the
input world are not rewritten or compacted. This is not a general LevelDB
write API. Chunk/actor writes, repair and original-world writes are unsupported.

## Observed map

Only coordinate records for the Overworld (0), Nether (1), or End (2) count.
Modern disk subchunks v8/v9 with fixed little-endian NBT block palettes are
decoded; X-Z-Y packed ordering, section Y and dimension are retained. In
surface/height mode each available column is searched downwards for the first
observed non-air block, not a raw lighting heightmap; a missing/unrecognized
higher section that has a stored but unknown payload cannot masquerade as a
known lower surface. Y slice is an actual horizontal plane, not an inferred
network of caves. A tile is exactly 16×16 cells. No-data cells are transparent;
visual block colors are BlockMC's original categorical palette, not textures.
The LRU stores at most 48 decoded tiles per open map. Outside saved bounds is
not necessarily air. Data3D biome layers use their stored numeric IDs, including
palette-reuse markers. Older Data2D biome columns can provide X-Z-only coverage.
Biome color is only a color key for an ID, not an invented biome name.

Player markers require persisted position and dimension. Chest/block entity
markers come from chunk NBT, including per-entry coordinates. Stored actor
markers use the chunk/dimension digp UID list and exact actorprefix keys; an
orphan actor without a validated dimension link is not guessed onto the map.
Some explicitly recognized vanilla types are labelled mobs; others retain a
broad entity category and their stored identifier. Legacy entity NBT may also
provide a chunk dimension. To constrain work, the audit caps marker record
inspection at 4,096 and marker display at 2,048, with a notice on truncation.
Confirmed generated-structure discovery and live/predicted mobs are not
implemented. Do not infer a structure from one chest or biome.

See engine unit tests and the project QA report for which fixtures and
platforms were actually exercised. Host interoperability with an independent
LevelDB reader or reading an existing save does not prove all current Bedrock
saves are compatible, nor that Minecraft will reopen every exported world.
