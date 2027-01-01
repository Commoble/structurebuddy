package net.commoble.structurebuddy.internal;

import java.util.List;
import java.util.Objects;

import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

import net.commoble.structurebuddy.api.ExtendedProjection;
import net.commoble.structurebuddy.api.JigsawConnectionToChild;
import net.commoble.structurebuddy.api.content.DynamicJigsawStructurePiece;

/**
 * Holds a jisgaw piece and its possible connections to potential child pieces
 * @param piece DynamicJigsawStructurePiece
 * @param shuffledConnectionsToChildren List of jigsaw connections in this parent piece pointing to potential child pieces
 * @param octree SubtractiveOctree representing the remaining space that child pieces can generate in
 * @param jigsawData JigsawData to be provided to this piece's potential child elements
 * @param depth iteration depth of this structure piece
 * @param placementPriority int indicating processing priority for this piece state relative to other unprocessed piece states (higher = sooner)
 * @param placementCounter int indicating when this piece was added to the queue (0, 1, 2, 3, etc). Used to break ties in the priority queue correctly for pieces with the same placement priority.
 * @param projection Primarily affects JigsawJunctions for beardified pieces
 */
@ApiStatus.Internal
public record OctreePieceState(
	DynamicJigsawStructurePiece piece,
	List<JigsawConnectionToChild> shuffledConnectionsToChildren,
	SubtractiveOctree octree,
	JigsawData jigsawData,
	int depth,
	int placementPriority,
	int placementCounter,
	ExtendedProjection projection) implements Comparable<OctreePieceState>
{
	@Override
	public int compareTo(@Nullable OctreePieceState that)
	{
		Objects.requireNonNull(that); // Comparable specifies an NPE must be thrown if `that` is null
		
		// placement priority : higher => earlier in list
		// if same, check placement counter: lower -> earlier in list
		// not using SequencedPriorityIterator because we need to pass the list of jigsaws from the queue to apis
		return this.placementPriority < that.placementPriority ? 1
			: this.placementPriority > that.placementPriority ? -1
			: this.placementCounter < that.placementCounter ? -1
			: this.placementCounter > that.placementCounter ? 1
			: 0;
	}
}
