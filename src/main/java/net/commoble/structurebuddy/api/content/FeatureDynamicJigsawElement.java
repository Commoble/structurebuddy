package net.commoble.structurebuddy.api.content;

import java.util.List;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.commoble.structurebuddy.api.DynamicJigsawBakeContext;
import net.commoble.structurebuddy.api.DynamicJigsawElement;
import net.commoble.structurebuddy.api.DynamicJigsawFillContext;
import net.commoble.structurebuddy.api.DynamicJigsawResult;
import net.commoble.structurebuddy.api.ExtendedProjection;
import net.commoble.structurebuddy.api.JigsawConnectionToChild;
import net.commoble.structurebuddy.api.JigsawConnectionToParent;
import net.commoble.structurebuddy.api.PieceFiller;
import net.commoble.structurebuddy.api.StructureBuddy;
import net.commoble.structurebuddy.api.StructureBuddyRegistries;
import net.commoble.structurebuddy.api.util.BoxBuddy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.FrontAndTop;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.FeaturePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.CornerConstraint;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * DynamicJigsawElement which places a ConfiguredFeature at the location of its jigsaw connection.
 * Roughly analogous to {@link FeaturePoolElement} but can connect to the parent piece more flexibly.
 * Still doesn't produce a bounding box around its feature to avoid overlap;
 * if a bounding box is desired, consider registering a DynamicJigsawElement type which generates the required blocks.
 * This element should not be used in a start pool as lack of bounding box is not valid for the start piece.
 * @param feature Holder of a ConfiguredFeature to generate
 * @param jigsawName Identifier of jigsaw connection to be targeted by parent, e.g. "minecraft:bottom"
 * @param projection If TERRAIN_MATCHING, feature origin will snap to the heightmap
 * @param groundLevelDelta Defaults to 0 (on ground), if using TERRAIN_MATCHING some features may need 1 (embeds jigsaw in ground)
 * @param cornerConstraint Optional CornerConstraint for filtering piece placement by world noise
 * @param overrideTerrainAdaptation Optional TerrainAdjustment to override from the structure definition
 */
public record FeatureDynamicJigsawElement(
	Holder<Feature> feature,
	Identifier jigsawName,
	ExtendedProjection projection,
	int groundLevelDelta,
	Optional<CornerConstraint> cornerConstraint,
	Optional<TerrainAdjustment> overrideTerrainAdaptation
	) implements DynamicJigsawElement
{
	private static final Logger LOGGER = LogUtils.getLogger();
	
	/** structurebuddy:dynamic_jigsaw_element_type / structurebuddy:feature */
	public static final ResourceKey<MapCodec<? extends DynamicJigsawElement>> KEY = ResourceKey.create(StructureBuddyRegistries.DYNAMIC_JIGSAW_ELEMENT_TYPE, StructureBuddy.id("feature"));
	/** holder */
	public static final DeferredHolder<MapCodec<? extends DynamicJigsawElement>, MapCodec<FeatureDynamicJigsawElement>> HOLDER = DeferredHolder.createCommon(KEY);
	/** minecraft:bottom, same as what FeaturePoolElement uses */
	public static final Identifier DEFAULT_JIGSAW_NAME = Identifier.withDefaultNamespace("bottom"); // same as FeaturePoolElement
	
	/**
	 * e.g.
	 <pre>
	 {
	 	"type": "structurebuddy:feature",
	 	"feature": "yourmod:tree", // id of configured_feature file
	 	"jigsaw_name": "tree_feature" // optional, defaults to minecraft:bottom if not specified"
	 }
	 </pre>
	 */
	public static final MapCodec<FeatureDynamicJigsawElement> CODEC = RecordCodecBuilder.mapCodec(builder -> builder.group(
			Feature.CODEC.fieldOf("feature").forGetter(FeatureDynamicJigsawElement::feature),
			Identifier.CODEC.optionalFieldOf("jigsaw_name", DEFAULT_JIGSAW_NAME).forGetter(FeatureDynamicJigsawElement::jigsawName),
			ExtendedProjection.CODEC.optionalFieldOf("projection", ExtendedProjection.RIGID_RESET_GROUND_LEVEL).forGetter(FeatureDynamicJigsawElement::projection),
			Codec.INT.optionalFieldOf("ground_level_delta", 0).forGetter(FeatureDynamicJigsawElement::groundLevelDelta),
			CornerConstraint.CODEC.optionalFieldOf("corner_constraint").forGetter(FeatureDynamicJigsawElement::cornerConstraint),
			TerrainAdjustment.CODEC.optionalFieldOf("override_terrain_adaptation").forGetter(FeatureDynamicJigsawElement::overrideTerrainAdaptation)
		).apply(builder, FeatureDynamicJigsawElement::new));
	
	/**
	 * Legacy constructor
	 * @param feature Holder of a ConfiguredFeature to generate
	 * @param jigsawName Identifier of jigsaw connection to be targeted by parent, e.g. "minecraft:bottom"
	 * 
	 * @deprecated use the full record constructor
	 */
	@Deprecated(forRemoval=true, since="26.4.1.6")
	public FeatureDynamicJigsawElement(Holder<Feature> feature, Identifier jigsawName)
	{
		this(feature, jigsawName, ExtendedProjection.RIGID_RESET_GROUND_LEVEL, 0, Optional.empty(), Optional.empty());
	}
			
	@Override
	public MapCodec<? extends DynamicJigsawElement> codec()
	{
		return CODEC;
	}

	@Override
	public DynamicJigsawResult bake(DynamicJigsawBakeContext context)
	{
		@Nullable JigsawConnectionToChild parent = context.parent();
		if (parent == null)
		{
			LOGGER.warn("{} cannot be a root element", this);
			return DynamicJigsawResult.invalid();
		}
		FrontAndTop parentOrientation = parent.orientation();
		BlockPos childPos = parent.pos().relative(parentOrientation.front());
		PieceFiller pieceFiller = new FeaturePieceFiller(feature);
		BoundingBox boundingBox = BoundingBox.fromCorners(childPos, childPos);
		FrontAndTop childOrientation = FrontAndTop.fromFrontAndTop(parentOrientation.front().getOpposite(), parentOrientation.top());
		JigsawConnectionToParent jigsaw = new JigsawConnectionToParent(
			childPos,
			childOrientation,
			this.jigsawName);
		// would be nice if we could configure this to generate before or after other pieces
		// but placement priority only affects jigsaw assembling for child jigsaws, of which we have none, not adding-blocks-to-chunks
		return new DynamicJigsawResult(
			data -> pieceFiller,
			boundingBox,
			this.projection,
			this.cornerConstraint,
			this.overrideTerrainAdaptation,
			this.groundLevelDelta,
			List.of(jigsaw),
			List.of(),
			DynamicJigsawResult.NOOP_ON_SELECTED);
	}
	
	/**
	 * PieceFiller used by the feature element. Places a feature at the specified location.
	 * @param feature Holder of ConfiguredFeature to generate
	 */
	public static record FeaturePieceFiller(Holder<Feature> feature) implements PieceFiller
	{
		/** structurebuddy:piece_filler_type / structurebuddy:feature */
		public static final ResourceKey<MapCodec<? extends PieceFiller>> KEY = ResourceKey.create(StructureBuddyRegistries.PIECE_FILLER_TYPE, StructureBuddy.id("feature"));
		/** holder */
		public static final DeferredHolder<MapCodec<? extends PieceFiller>, MapCodec<FeaturePieceFiller>> HOLDER = DeferredHolder.createCommon(KEY);
		/**
		 * e.g.
		 <pre>
		 {
		 	"feature": "yourmod:tree", // id of some configured_feature to generate
		 }
		 </pre>
		 */
		public static final MapCodec<? extends PieceFiller> CODEC = Feature.CODEC.fieldOf("feature")
			.xmap(FeaturePieceFiller::new, FeaturePieceFiller::feature);
		
		
		/**
		 * Legacy constructor
		 * @param feature Holder of ConfiguredFeature to generate
		 * @param featurePos not used
		 * 
		 * @deprecated Use the full record constructor
		 */
		@Deprecated(forRemoval=true, since="26.4.1.6")
		public FeaturePieceFiller(Holder<Feature> feature, BlockPos featurePos)
		{
			this(feature);
		}
		
		@Override
		public MapCodec<? extends PieceFiller> codec()
		{
			return CODEC;
		}

		@Override
		public void fill(DynamicJigsawFillContext context)
		{
			BlockPos featurePos = BoxBuddy.minCorner(context.pieceBoundingBox());
			if (context.chunkBoundingBox().isInside(featurePos))
			{
				this.feature.value().place(context.level(), context.chunkGenerator(), context.random(), featurePos);
			}
		}
	}

}
