# 26.5.1.7
* Fix issue with terrain-matching pieces' children having wrong jigsaw positions

# 26.4.1.6
* Added support for terrain matching and corner constraints in dynamic jigsaw structures and improved beardifying support
* Added fields to `structurebuddy:structure_template` dynamic jigsaw elements:
  * `"projection"`: optional, can be "rigid", "terrain_matching", or "rigid_preserve_ground_level" (old behavior, default if not specified) and affects template projection and beardifying
    * "rigid" act like vanilla jigsaw template pieces;
    the template will not be projected to the heightmap,
    and if beardified, beards will be placed at the parent piece's ground level
    * "terrain_matching" acts like vanilla jigsaw pieces;
    the template will be projected to the heightmap,
    and beardifying will be disabled for this piece
    * "rigid_reset_ground_level" acts like vanilla non-jigsaw pieces,
    beardifying will place beards at the piece's ground level
  * `"ground_level_delta"`: optional integer, defaults to 0; affects beardifying and terrain matching
    * ignored if projection is "rigid"
  * `"corner_constraint"`: optional list of corner constraint objects, see https://minecraft.wiki/w/Java_Edition_26.4_Snapshot_6 for details
  * `"override_terrain_adaptation"`: optional beardifier type ("none", "beard_thin", etc), overrides the beardifier set by the structure definition if present
* Added fields to `structurebuddy:feature` dynamic jigsaw elements:
  * `"projection"`: can be "rigid", "terrain_matching", or "rigid_preserve_ground_level" (old default)
  * `"ground_level_delta"`: optional int, defaults to 0
  * `"corner_constraint"`: optional list of corner constraints
  * `"override_terrain_adaptation"`: optional beardifier type
* Added fields to `structurebuddy:box` dynamic jigsaw elements:
  * `"projection"`: can be "rigid" or "rigid_preserve_ground_level" (old default), terrain matching not currently supported
  * `"ground_level_delta"`: optional int, defaults to 0
  * `"corner_constraint"`: optional list of corner constraints
  * `"override_terrain_adaptation"`: optional beardifier type

# 25.4.1.5
* Fix BoxDynamicJigsawElement using xSize for all three axes

# 26.4.1.4
* Fix BoxSize codec

# 26.4.1.3
* Fix BoxDynamicJigsawElement not parsing BoxSizes

# 26.4.1.2
* Include parent structure piece in DynamicJigsawBakeContext
* BoxDynamicJigsawElement now supports inheriting axis lengths from parent piece

# 26.4.1.1
* Fix project_start_to_heightmap not working in dynamic jigsaw structures
* Fix structure processor entity processors being able to pass null StructureTemplates to neo APIs

# 26.4.1.0
* Update to MC 26.4.1

# 26.3.0.5
* Fix crash from set data processor being registered under the wrong id

# 26.3.0.4
* Added structurebuddy:set_data Structure Processor type which adds blockentity data to specified blocks

# 26.3.0.3
* Fix FixBlockAttachedEntitiesProcessor breaking block attached entities; it now does nothing and is deprecated for removal; Mojang has fixed the relevant bug, see https://mojira.dev/MC-252934

# 26.3.0.2
* Update to MC 26.3 / Neoforge 26.3.0.76

# 26.3.0.1
* Update to MC 26.3 / Neoforge 26.3.0.48-beta

# 26.1.0.1
* Fix item frame loot processor crashing when the rolled loot table has no items

# 26.1.0.0
* Now exists
