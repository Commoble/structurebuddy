package net.commoble.structurebuddy.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;

import com.google.common.base.Suppliers;
import com.google.common.collect.Lists;

import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.commoble.structurebuddy.api.DynamicJigsawBakeContext;
import net.commoble.structurebuddy.api.DynamicJigsawElement;
import net.commoble.structurebuddy.api.DynamicJigsawPool;
import net.commoble.structurebuddy.api.DynamicJigsawResult;
import net.commoble.structurebuddy.api.ExtendedProjection;
import net.commoble.structurebuddy.api.JigsawConnectionToChild;
import net.commoble.structurebuddy.api.JigsawConnectionToParent;
import net.commoble.structurebuddy.api.PieceFiller;
import net.commoble.structurebuddy.api.StructureBuddyRegistries;
import net.commoble.structurebuddy.api.content.DynamicJigsawStructure.DynamicJigsawStructureParams;
import net.commoble.structurebuddy.api.content.DynamicJigsawStructurePiece;
import net.commoble.structurebuddy.api.content.EmptyDynamicJigsawElement;
import net.commoble.structurebuddy.api.util.BoxBuddy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Holder.Reference;
import net.minecraft.core.HolderGetter;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.Structure.GenerationContext;
import net.minecraft.world.level.levelgen.structure.Structure.StructureSettings;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.DimensionPadding;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool.Projection;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure.MaxDistance;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * Structure placer for dynamic jigsaw structures.
 * Similar to JigsawPlacement but uses an octree implementation for piece fitting instead of VoxelShapes, which makes it run much faster for high iteration levels.
 * @param jigsawPools Registry of DynamicJigsawPools
 * @param maxDepth int maximum iteration depth of jigsaw tree
 * @param chunkGenerator ChunkGenerator
 * @param structureTemplateManager StructureTemplateManager
 * @param pieces List of jigsaw pieces which have been selected and fitted into the jigsaw tree
 * @param random RandomSource suitable for invoking during worldgen
 * @param placingQueue PriorityQueue of potential child-facing connections yet to be evaluated
 */
@ApiStatus.Internal
public record OctreeJigsawPlacer(HolderGetter<DynamicJigsawPool> jigsawPools, int maxDepth, ChunkGenerator chunkGenerator, StructureTemplateManager structureTemplateManager, List<DynamicJigsawStructurePiece> pieces, RandomSource random, PriorityQueue<OctreePieceState> placingQueue)
{
	private static final Logger LOGGER = LogManager.getLogger();
	private static final Supplier<List<JigsawConnectionToChild>> NO_AVAILABLE_CONNECTIONS = () -> List.of();
	
	/**
	 * {@return Optional Structure GenerationStub if we can place a structure, empty if we can't}
	 * @param context GenerationContext
	 * @param structureSettings StructureSettings
	 * @param params DynamicJigsawStructureParams
	 * @param chunkCornerAtHeightProvider BlockPos in absolute world space in the origin column (minimal x/z) of some chunk,
	 * with a y-level given by a HeightProvider (which can give values relative to the top/bottom of the world but not relative
	 * to the heightmap, that has to be calculated separately); if a heightmap is given by the params, this is added to the heightmap
	 */
	@ApiStatus.Internal
	public static Optional<Structure.GenerationStub> addPieces(Structure.GenerationContext context, StructureSettings structureSettings, DynamicJigsawStructureParams params, BlockPos chunkCornerAtHeightProvider)
	{
		HolderGetter.Provider registries = context.registryAccess();
		ChunkGenerator chunkGenerator = context.chunkGenerator();
		StructureTemplateManager structureTemplateManager = context.structureTemplateManager();
		LevelHeightAccessor heightAccessor = context.heightAccessor();
		WorldgenRandom rand = context.random();
		RandomState randomState = context.randomState();
		HolderGetter<DynamicJigsawPool> templatePools = registries.lookupOrThrow(StructureBuddyRegistries.DYNAMIC_JIGSAW_POOL);
		Rotation rotation = Rotation.getRandom(rand);
		var startPoolHolder = params.startPool();
		DynamicJigsawPool startPool = startPoolHolder.value();
		DynamicJigsawElement startElement = startPool.combinedElements().get().getRandomOrThrow(rand).value();
		if (startElement == EmptyDynamicJigsawElement.INSTANCE)
		{
			return Optional.empty();
		}
		
		// what exactly do we want to do here
		// baking the piece will give us a local bounding box in an arbitrary reference frame,
		// and some jigsaws in the same reference frame as the box
		// we want to adjust both by the same amount,
		// such that the box's center is at heightprovider + heightmap - groundLevelDelta
		// before we do that, we first have to estimate the height using the structure origin
		
		int chunkCornerX = chunkCornerAtHeightProvider.getX();
		int heightProviderY = chunkCornerAtHeightProvider.getY();
		int chunkCornerZ = chunkCornerAtHeightProvider.getZ();
		int startHeightAtChunkCorner = params.projectStartToHeightmap()
			.map(heightmap -> heightProviderY + chunkGenerator.getFirstFreeHeight(chunkCornerX, chunkCornerZ, heightmap, heightAccessor, randomState))
			.orElse(heightProviderY);
		BlockPos estimatedStructureOrigin = new BlockPos(
			chunkCornerX,
			startHeightAtChunkCorner,
			chunkCornerZ);
		
		JigsawData jigsawData = new JigsawData(new Reference2ObjectOpenHashMap<>(), new Reference2ObjectOpenHashMap<>());
		DynamicJigsawResult results = startElement.bake(new DynamicJigsawBakeContext(context, new SubtractiveOctree.NonEmpty(BoundingBox.infinite()), null, null, estimatedStructureOrigin, NO_AVAILABLE_CONNECTIONS, jigsawData, rotation, params.liquidSettings()));
		TerrainAdjustment terrainAdaptation = results.getTerrainAdaptation(structureSettings.terrainAdaptation());
		int groundLevelDelta = results.groundLevelDelta();
		
		// the bounding box (and jigsaws) are in an arbitrary reference frame, determine the offset to apply
		BoundingBox localBoundingBox = results.localBoundingBox();
		BlockPos initialReferenceFrame = BoxBuddy.minCorner(localBoundingBox);
		BlockPos offsetFromInitialReferenceFrameToOrigin = estimatedStructureOrigin.subtract(initialReferenceFrame);
		BoundingBox estimatedStartBounds = results.boundingBox(offsetFromInitialReferenceFrameToOrigin);
		
		// now we have a box whose min corner matches the structure origin (including heightmap)
		// but we want the center of the box to be at the heightmap + heightprovider (minus ground level delta)
		int centerX = (estimatedStartBounds.maxX() + estimatedStartBounds.minX()) / 2;
		int centerZ = (estimatedStartBounds.maxZ() + estimatedStartBounds.minZ()) / 2;
		int startHeightAtCenter = params.projectStartToHeightmap()
			.map(heightmap -> heightProviderY + chunkGenerator.getFirstFreeHeight(centerX, centerZ, heightmap, heightAccessor, randomState))
			.orElse(heightProviderY);
		int startHeight = startHeightAtCenter - groundLevelDelta;
		BoundingBox startBounds = estimatedStartBounds.moved(0, startHeight - estimatedStartBounds.minY(), 0);
		BlockPos finalReferenceFrame = BoxBuddy.minCorner(startBounds);
		BlockPos offsetFromInitialReferenceFrameToFinalReferenceFrame = finalReferenceFrame.subtract(initialReferenceFrame);
		
		List<JigsawConnectionToChild> shuffledJigsawsConnectingToChildren = results.offsetShuffledConnectionsToChildren(offsetFromInitialReferenceFrameToFinalReferenceFrame);

		results.onSelected().accept(jigsawData, rand);
		PieceFiller pieceFiller = results.pieceFillerFactory().apply(jigsawData);
		
		DynamicJigsawStructurePiece startPiece = new DynamicJigsawStructurePiece(
			structureTemplateManager,
			pieceFiller,
			rotation,
			startBounds,
			0,
			params.liquidSettings(),
			terrainAdaptation,
			groundLevelDelta,
			new ArrayList<>(),
			jigsawData.toMap());
		
		DimensionPadding dimensionPadding = params.dimensionPadding();
		if (JigsawPlacement.isStartTooCloseToWorldHeightLimits(heightAccessor, dimensionPadding, startBounds))
		{
			LOGGER.debug("Center piece {} with bounding box {} does not fit dimension padding {}", startElement, startBounds, dimensionPadding);
			return Optional.empty();
		}
		
		boolean passesCornerConstraint = results.cornerConstraint()
			.map(constraint -> constraint.test(startBounds, randomState))
			.orElse(true);
		if (!passesCornerConstraint)
		{
			return Optional.empty();
		}
		
		BlockPos structureOrigin = new BlockPos(centerX, startHeight, centerZ);
		return Optional.of(new Structure.GenerationStub(structureOrigin, builder -> {
			List<DynamicJigsawStructurePiece> pieces = Lists.newArrayList();
			pieces.add(startPiece);
			int maxDepth = params.size();
			if (maxDepth > 0)
			{
				MaxDistance maxDistanceFromCenter = params.maxDistanceFromCenter();
				OctreeJigsawPlacer placer = new OctreeJigsawPlacer(templatePools, maxDepth, chunkGenerator, structureTemplateManager, pieces, rand, new PriorityQueue<>());
				BoundingBox totalBounds = new BoundingBox(
					centerX-maxDistanceFromCenter.horizontal(),
					Math.max(startHeight-maxDistanceFromCenter.vertical(), heightAccessor.getMinY() + dimensionPadding.bottom()),
					centerZ-maxDistanceFromCenter.horizontal(),
					centerX+maxDistanceFromCenter.horizontal(),
					Math.min(startHeight+maxDistanceFromCenter.vertical(), heightAccessor.getMaxY() - dimensionPadding.top()),
					centerZ+maxDistanceFromCenter.horizontal());
				SubtractiveOctree octree = new SubtractiveOctree.NonEmpty(totalBounds);
				boolean totallySubtracted = octree.subtract(startBounds);
				if (totallySubtracted)
				{
					octree = SubtractiveOctree.Empty.INSTANCE;
				}
				int placementCounter = 0;
				placer.placingQueue.add(new OctreePieceState(
					startPiece,
					shuffledJigsawsConnectingToChildren,
					octree,
					jigsawData,
					0,
					0,
					placementCounter++,
					results.projection()));
				while (!placer.placingQueue.isEmpty())
				{
					OctreePieceState state = placer.placingQueue.remove();
					placementCounter = placer.tryPlacingChildren(context, structureSettings, params, state, structureOrigin, params.liquidSettings(), placementCounter);
				}
				
				pieces.forEach(builder::addPiece);
			}
		}));
	}
	
	@SuppressWarnings("deprecation")
	private static Predicate<Holder<DynamicJigsawPool>> isValidPool(ResourceKey<DynamicJigsawPool> location)
	{
		return pool -> (!pool.value().elements().isEmpty()) || (!pool.value().delegates().isEmpty()) || location == DynamicJigsawPool.EMPTY;
	}
	
	private int tryPlacingChildren(GenerationContext context, StructureSettings structureSettings, DynamicJigsawStructureParams params, OctreePieceState state, BlockPos structureOrigin, LiquidSettings liquidSettings, int placementCounter)
	{
		SubtractiveOctree totalOctree = state.octree();
		DynamicJigsawStructurePiece parentPiece = state.piece();
		BoundingBox parentBounds = parentPiece.getBoundingBox();
		int parentBoxY = parentBounds.minY();
		SubtractiveOctree parentOctree = new SubtractiveOctree.NonEmpty(parentBounds);
		JigsawData parentData = state.jigsawData();
		ExtendedProjection parentProjection = state.projection();
		RandomState randomState = context.randomState();
		
		forEachJigsaw:
		for (JigsawConnectionToChild parentJigsaw : state.shuffledConnectionsToChildren())
		{
			Direction jigsawFacing = parentJigsaw.orientation().front();
			BlockPos parentJigsawPos = parentJigsaw.pos();
			BlockPos childJigsawPos = parentJigsawPos.relative(jigsawFacing);
			boolean inside = parentBounds.isInside(childJigsawPos);
			SubtractiveOctree permittedSpace = inside
				? parentOctree
				: totalOctree;
			// if the parent is pointing at a position that's no longer available, skip it
			if (!permittedSpace.containsPos(childJigsawPos))
				continue;

			ResourceKey<DynamicJigsawPool> poolKey = parentJigsaw.pool();
			Optional<Reference<DynamicJigsawPool>> maybePool = this.jigsawPools.get(poolKey)
				.filter(isValidPool(poolKey));
			if (maybePool.isEmpty())
			{
				LOGGER.warn("Empty or non-existent pool: {}", poolKey);
				continue;
			}
			int parentJigsawHeightmapY = Integer.MIN_VALUE;
			boolean parentRigid = parentProjection.projection() == Projection.RIGID;
			int parentJigsawLocalY = parentJigsawPos.getY() - parentBoxY; 
			Reference<DynamicJigsawPool> poolHolder = maybePool.get();
			DynamicJigsawPool pool = poolHolder.value();
			List<Holder<DynamicJigsawElement>> elements = new ArrayList<>();
			if (state.depth() != this.maxDepth)
			{
				elements.addAll(pool.getShuffledElements(this.random));
				elements.addAll(pool.getShuffledFallbacks(this.random, true));
			}
			else
			{
				elements.addAll(pool.getShuffledFallbacks(this.random, false));	
			}
			for (Holder<DynamicJigsawElement> childElementHolder : elements)
			{
				DynamicJigsawElement childElement = childElementHolder.value();
				if (childElement == EmptyDynamicJigsawElement.INSTANCE)
				{
					break;
				}
				// list of remaining connections is expensive to make
				// so only generate it if actually asked for
				// and then we can give the same list to different rotation and jigsaw-of-child attempts
				// once a rotation-and-jigsaw-of-child is chosen, we loop back to the top up there and do not try to bake this piece again
				// so this is the best place to memoize the list
				Supplier<List<JigsawConnectionToChild>> remainingConnections = inside
					? NO_AVAILABLE_CONNECTIONS
					: Suppliers.memoize(() -> {
						List<JigsawConnectionToChild> results = new ArrayList<>();
						for (var remainingState : this.placingQueue)
						{
							for (var remainingJigsaw : remainingState.shuffledConnectionsToChildren())
							{
								BlockPos requiredOpenPos = remainingJigsaw.pos().relative(remainingJigsaw.orientation().front());
								if (permittedSpace.containsPos(requiredOpenPos))
								{
									results.add(remainingJigsaw);
								}
							}
						}
						return results;
					});
				for (Rotation childRotation : Rotation.getShuffled(this.random))
				{
					JigsawData childData = parentData.fork();
					DynamicJigsawResult childResults = childElement.bake(new DynamicJigsawBakeContext(context, permittedSpace, parentJigsaw, parentPiece, structureOrigin, remainingConnections, childData, childRotation, liquidSettings));
					List<JigsawConnectionToParent> localChildJigsaws = childResults.shuffledLocalConnectionsToParent();
					for (JigsawConnectionToParent localChildJigsaw : localChildJigsaws)
					{
						if (parentJigsaw.canAttach(localChildJigsaw))
						{
							// to make things saner, let's normalize the child to 0-origin coordinates
							BlockPos minChildCorner = BoxBuddy.minCorner(childResults.localBoundingBox());
							BoundingBox localChildBounds = childResults.boundingBox(minChildCorner.multiply(-1));
							BlockPos initialLocalChildPos = localChildJigsaw.pos();
							BlockPos localChildJigsawPos = initialLocalChildPos.subtract(minChildCorner);
							// if local child pos is 1,0,0 and absolute child pos is 100,64,100
							// then this becomes 99,64,100
							// which is the offset to add to the local child jigsaws and bounds
							BlockPos offsetFromNormalizedChildPosToFinalChildPos = childJigsawPos.subtract(localChildJigsawPos);
							BoundingBox estimatedFinalChildBounds = localChildBounds.moved(offsetFromNormalizedChildPosToFinalChildPos.getX(), offsetFromNormalizedChildPosToFinalChildPos.getY(), offsetFromNormalizedChildPosToFinalChildPos.getZ());
							int estimatedChildBoundsFloor = estimatedFinalChildBounds.minY();
							ExtendedProjection childProjection = childResults.projection();
							boolean childRigid = childResults.projection().projection() == Projection.RIGID;
							boolean childPreservesGroundLevel = childProjection.preservesGroundLevel();
							int childJigsawLocalY = localChildJigsawPos.getY();
							int deltaY = parentJigsawLocalY - childJigsawLocalY + jigsawFacing.getStepY();
							boolean bothRigid = parentRigid && childRigid;
							if (!bothRigid && parentJigsawHeightmapY == Integer.MIN_VALUE)
							{
								parentJigsawHeightmapY = chunkGenerator.getFirstFreeHeight(
									parentJigsawPos.getX(),
									parentJigsawPos.getZ(),
									Heightmap.Types.WORLD_SURFACE_WG,
									context.heightAccessor(),
									randomState);
							}
							int childBoxY = bothRigid
								? parentBoxY + deltaY
								: parentJigsawHeightmapY - childJigsawLocalY;
							BoundingBox childBounds = estimatedFinalChildBounds.moved(0, childBoxY - estimatedChildBoundsFloor, 0);
							
							if (permittedSpace.contains(childBounds)
								&& childResults.cornerConstraint()
									.map(constraint -> constraint.test(childBounds, randomState))
									.orElse(true))
							{
								int parentGroundLevelDelta = parentPiece.getBeardifierGroundLevelDelta();
								int childGroundLevelDelta = childPreservesGroundLevel
									? parentGroundLevelDelta - deltaY
									: childResults.groundLevelDelta();
								permittedSpace.subtract(childBounds);
								int nextDepth = state.depth() + 1;
								childResults.onSelected().accept(childData, this.random);
								PieceFiller childPieceFiller = childResults.pieceFillerFactory().apply(childData);
								TerrainAdjustment childTerrainAdaptation = childResults.getTerrainAdaptation(structureSettings.terrainAdaptation());
								if (!parentRigid && !childRigid && parentJigsawHeightmapY == Integer.MIN_VALUE)
								{
									parentJigsawHeightmapY = this.chunkGenerator.getFirstFreeHeight(
										parentJigsawPos.getX(),
										parentJigsawPos.getZ(),
										Heightmap.Types.WORLD_SURFACE_WG,
										context.heightAccessor(),
										randomState);
								}
								int junctionY =
									parentRigid ? parentBoxY + parentJigsawLocalY
									: childRigid ? childBoxY + childJigsawLocalY
									: parentJigsawHeightmapY + deltaY / 2;
																
								DynamicJigsawStructurePiece childPiece = new DynamicJigsawStructurePiece(
									this.structureTemplateManager,
									childPieceFiller,
									childRotation,
									childBounds,
									nextDepth,
									liquidSettings,
									childTerrainAdaptation,
									childGroundLevelDelta,
									new ArrayList<>(),
									childData.toMap());
								
								if (parentPiece.getTerrainAdjustment() != TerrainAdjustment.NONE
									&& childTerrainAdaptation != TerrainAdjustment.NONE)
								{
									parentPiece.addJunction(new JigsawJunction(
										childJigsawPos.getX(),
										junctionY - parentJigsawLocalY + parentGroundLevelDelta,
										childJigsawPos.getZ(),
										deltaY,
										childProjection.projection()));
									childPiece.addJunction(new JigsawJunction(
										parentJigsawPos.getX(),
										junctionY - childJigsawLocalY + childGroundLevelDelta,
										parentJigsawPos.getZ(),
										-deltaY,
										parentProjection.projection()));
								}
								
								this.pieces.add(childPiece);
								if (nextDepth <= this.maxDepth)
								{
									BlockPos finalChildReferenceFrame = BoxBuddy.minCorner(childBounds);
									BlockPos offsetFromInitialChildToFinalChild = finalChildReferenceFrame.subtract(minChildCorner);
									List<JigsawConnectionToChild> absoluteChildJigsaws = childResults.offsetShuffledConnectionsToChildren(offsetFromInitialChildToFinalChild);
									this.placingQueue.add(new OctreePieceState(
										childPiece,
										absoluteChildJigsaws,
										permittedSpace,
										childData,
										nextDepth,
										localChildJigsaw.placementPriority(),
										placementCounter++,
										childProjection));
								}
								continue forEachJigsaw;
							}
						}
					}
				}
			}
		}
		return placementCounter;
	}
}
