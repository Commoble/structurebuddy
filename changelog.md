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
