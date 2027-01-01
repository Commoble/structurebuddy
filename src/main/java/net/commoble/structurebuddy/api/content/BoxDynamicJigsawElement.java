package net.commoble.structurebuddy.api.content;

import java.util.EnumSet;
import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.commoble.structurebuddy.api.BoxBakeContext;
import net.commoble.structurebuddy.api.BoxElement;
import net.commoble.structurebuddy.api.BoxResult;
import net.commoble.structurebuddy.api.BoxSize;
import net.commoble.structurebuddy.api.DynamicJigsawBakeContext;
import net.commoble.structurebuddy.api.DynamicJigsawElement;
import net.commoble.structurebuddy.api.DynamicJigsawResult;
import net.commoble.structurebuddy.api.ExtendedProjection;
import net.commoble.structurebuddy.api.StructureBuddy;
import net.commoble.structurebuddy.api.StructureBuddyRegistries;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.templatesystem.CornerConstraint;
import net.neoforged.neoforge.registries.DeferredHolder;

/// DynamicJigsawElement which delegates to a box element within a box of some random size.
/// TERRAIN_MATCHING projection is not currently supported by this element.
/// 
/// @param element BoxElement to generate in the generated box
/// @param xSpan BoxSize to generate the width of the box
/// @param ySpan BoxSize to generate the height of the box
/// @param zSpan BoxSize to generate the length of the box
/// @param cornerConstraint Optional CornerConstraint for filtering piece placement by world noise
/// @param overrideTerrainAdaptation If present, overrides terrain adaptation set by the structure definition
/// @param projection can be RIGID_RESET_GROUND_LEVEL (default) or RIGID, TERRAIN_MATCHING not currently supported
/// @param groundLevelDelta Where to put the ground (relative to the bottom of the piece) if beardifying is enabled
public record BoxDynamicJigsawElement(
	Holder<BoxElement> element,
	BoxSize xSpan,
	BoxSize ySpan,
	BoxSize zSpan,
	Optional<CornerConstraint> cornerConstraint,
	Optional<TerrainAdjustment> overrideTerrainAdaptation,
	ExtendedProjection projection,
	int groundLevelDelta
	) implements DynamicJigsawElement
{
	/** structurebuddy:dynamic_pool_element_type / structurebuddy:box */
	public static final ResourceKey<MapCodec<? extends DynamicJigsawElement>> KEY = ResourceKey.create(StructureBuddyRegistries.DYNAMIC_JIGSAW_ELEMENT_TYPE, StructureBuddy.id("box"));
	/** holder */
	public static final DeferredHolder<MapCodec<? extends DynamicJigsawElement>, MapCodec<EmptyDynamicJigsawElement>> HOLDER = DeferredHolder.createCommon(KEY);
	
	/// For example:
	/// ```json
	/// {
	/// 	"element": {
	/// 		// box element
	/// 	},
	/// 	"x_size": 5,
	/// 	"z_size": 5,
	/// 	"y_size": {
	/// 		"type": "uniform",
	/// 		"min_inclusive": 3,
	/// 		"max_inclusive": 10
	/// 	}
	/// }
	/// ```
	/// 
	/// Or using ParentedBoxSize:
	/// ```json
	/// {
	/// 	"element": {
	/// 		// box element
	/// 	},
	/// 	"x_size": {
	/// 		"inherit": "always"
	/// 	},
	/// 	"z_size": {
	/// 		"inherit": "always"
	/// 	},
	/// 	"y_size": 5
	/// }
	/// ```
	public static final MapCodec<BoxDynamicJigsawElement> CODEC = RecordCodecBuilder.mapCodec(builder -> builder.group(
			BoxElement.CODEC.fieldOf("element").forGetter(BoxDynamicJigsawElement::element),
			BoxSize.CODEC.fieldOf("x_size").forGetter(BoxDynamicJigsawElement::xSpan),
			BoxSize.CODEC.fieldOf("y_size").forGetter(BoxDynamicJigsawElement::ySpan),
			BoxSize.CODEC.fieldOf("z_size").forGetter(BoxDynamicJigsawElement::zSpan),
			CornerConstraint.CODEC.optionalFieldOf("corner_constraint").forGetter(BoxDynamicJigsawElement::cornerConstraint),
			TerrainAdjustment.CODEC.optionalFieldOf("terrain_adaptation").forGetter(BoxDynamicJigsawElement::overrideTerrainAdaptation),
			ExtendedProjection.CODEC.optionalFieldOf("projection", ExtendedProjection.RIGID_RESET_GROUND_LEVEL).forGetter(BoxDynamicJigsawElement::projection),
			Codec.INT.optionalFieldOf("ground_level_delta", 0).forGetter(BoxDynamicJigsawElement::groundLevelDelta)
		).apply(builder, BoxDynamicJigsawElement::new));

	/// Deprecated constructor
	/// @param element BoxElement to generate in the generated box
	/// @param xSpan BoxSize to generate the width of the box
	/// @param ySpan BoxSize to generate the height of the box
	/// @param zSpan BoxSize to generate the length of the box
	/// 
	/// @deprecated Use the record constructor
	@Deprecated(forRemoval=true, since="26.4.1.6")
	public BoxDynamicJigsawElement(
		Holder<BoxElement> element,
		BoxSize xSpan,
		BoxSize ySpan,
		BoxSize zSpan)
	{
		this(element, xSpan, ySpan, zSpan, Optional.empty(), Optional.empty(), ExtendedProjection.RIGID_RESET_GROUND_LEVEL, 0);
	}

	/**
	 * Deprecated constructor
	 * @param element BoxElement to generate in the generated box
	 * @param xSize width of the box
	 * @param ySize height of the box
	 * @param zSize length of the box
	 * 
	 * @deprecated Use the record constructor
	 */
	@Deprecated(forRemoval=true, since="26.4.1.2")
	public BoxDynamicJigsawElement(
		Holder<BoxElement> element,
		IntProvider xSize,
		IntProvider ySize,
		IntProvider zSize)
	{
		this(
			element,
			new BoxSize.SimpleBoxSize(xSize),
			new BoxSize.SimpleBoxSize(ySize),
			new BoxSize.SimpleBoxSize(zSize),
			Optional.empty(),
			Optional.empty(),
			ExtendedProjection.RIGID_RESET_GROUND_LEVEL,
			0);
	}
	
	/**
	 * {@return xsize}
	 * @deprecated prefer xSpan
	 */
	@Deprecated(forRemoval=true, since="26.4.1.2")
	public IntProvider xSize()
	{
		if (this.xSpan instanceof BoxSize.SimpleBoxSize simple)
		{
			return simple.size();
		}
		throw new IllegalStateException("Caller does not support BoxSize");
	}

	
	/**
	 * {@return ysize}
	 * @deprecated prefer ySpan
	 */
	@Deprecated(forRemoval=true, since="26.4.1.2")
	public IntProvider ySize()
	{
		if (this.ySpan instanceof BoxSize.SimpleBoxSize simple)
		{
			return simple.size();
		}
		throw new IllegalStateException("Caller does not support BoxSize");
	}

	
	/**
	 * {@return zsize}
	 * @deprecated prefer zSpan
	 */
	@Deprecated(forRemoval=true, since="26.4.1.2")
	public IntProvider zSize()
	{
		if (this.zSpan instanceof BoxSize.SimpleBoxSize simple)
		{
			return simple.size();
		}
		throw new IllegalStateException("Caller does not support BoxSize");
	}

	@Override
	public MapCodec<? extends DynamicJigsawElement> codec()
	{
		return CODEC;
	}

	@Override
	public DynamicJigsawResult bake(DynamicJigsawBakeContext context)
	{
		int xSize = this.xSpan.getSize(context, Direction.Axis.X);
		int ySize = this.ySpan.getSize(context, Direction.Axis.Y);
		int zSize = this.zSpan.getSize(context, Direction.Axis.Z);
		if (xSize < 1 || ySize < 1 || zSize < 1)
		{
			return DynamicJigsawResult.invalid();
		}
		BoundingBox box = new BoundingBox(
			0,
			0,
			0,
			xSize-1,
			ySize-1,
			zSize-1);
		
		BoxResult boxResult = this.element.value().bake(new BoxBakeContext(
			context.generationContext(),
			box,
			EnumSet.allOf(Direction.class),
			context.data(),
			context.rotation(),
			context.liquidSettings()));
		return new DynamicJigsawResult(
			boxResult.pieceFillerFactory(),
			box,
			projection,
			this.cornerConstraint,
			this.overrideTerrainAdaptation,
			this.groundLevelDelta,
			boxResult.connectionsToParent(),
			boxResult.connectionsToChildren(),
			boxResult.onSelected());
	}
}
