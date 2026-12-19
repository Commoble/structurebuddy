package net.commoble.structurebuddy.api.content;

import org.jspecify.annotations.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.commoble.structurebuddy.api.StructureBuddy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.codec.RegistryCodecs;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.neoforged.neoforge.registries.DeferredHolder;

/// StructureProcessor which sets blockentity data in specified blocks
/// Data is applied in a merge operation
/// @param blocks HolderSet of blocks to apply data to
/// @param data CompoundTag of blockentity data
/// @param probability Float between 0.0 and 1.0 inclusive, probability of applying this data
public record SetDataProcessor(
	HolderSet<Block> blocks,
	CompoundTag data,
	float probability
	) implements StructureProcessor
{
	/** minecraft:worldgen/structure_processor / structurebuddy:set_data **/
	public static final ResourceKey<MapCodec<? extends StructureProcessor>> KEY = ResourceKey.create(Registries.STRUCTURE_PROCESSOR, StructureBuddy.id("set_data"));
	/** holder **/
	public static final DeferredHolder<MapCodec<? extends StructureProcessor>, MapCodec<ProcessorListProcessor>> HOLDER = DeferredHolder.createCommon(KEY);

	/// ```json
	/// {
	/// 	"processor_type": "structurebuddy:set_data",
	/// 	"blocks": "#block_holderset",
	/// 	"data": {}, // blockentity NBT compoundtag
	/// 	"probability": 1.0 // defaults to 1
	/// }
	/// ```
	public static final MapCodec<SetDataProcessor> CODEC = RecordCodecBuilder.mapCodec(builder -> builder.group(
			RegistryCodecs.holderSet(Registries.BLOCK).fieldOf("blocks").forGetter(SetDataProcessor::blocks),
			CompoundTag.CODEC.fieldOf("data").forGetter(SetDataProcessor::data),
			Codec.FLOAT.optionalFieldOf("probability", 1F).forGetter(SetDataProcessor::probability)
		).apply(builder, SetDataProcessor::new));
	
	@Override
	public MapCodec<? extends StructureProcessor> codec()
	{
		return CODEC;
	}

	@Override
	public @Nullable StructureBlockInfo processBlock(LevelReader level, BlockPos targetPosition, BlockPos referencePos, StructureBlockInfo originalBlockInfo,
		StructureBlockInfo processedBlockInfo, StructurePlaceSettings settings, @Nullable StructureTemplate template)
	{
		BlockPos pos = processedBlockInfo.pos();
        RandomSource random = settings.getRandom(pos);
		BlockState state = processedBlockInfo.state();
		if (random.nextFloat() < this.probability && state.is(this.blocks))
		{
			@Nullable CompoundTag oldTag = processedBlockInfo.nbt();
			CompoundTag baseTag = oldTag == null
				? new CompoundTag()
				: oldTag.copy();
			return new StructureBlockInfo(
				pos,
				state,
				baseTag.merge(this.data));
		}
		else
		{
			return processedBlockInfo;
		}
	}
}
