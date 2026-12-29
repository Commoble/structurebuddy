package net.commoble.structurebuddy.api;

import java.util.Optional;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.commoble.structurebuddy.api.BoxSize.ParentedBoxSize;
import net.commoble.structurebuddy.api.BoxSize.SimpleBoxSize;
import net.commoble.structurebuddy.api.content.BoxDynamicJigsawElement;
import net.commoble.structurebuddy.api.content.DynamicJigsawStructurePiece;
import net.commoble.structurebuddy.api.util.BoxBuddy;
import net.minecraft.core.Direction;
import net.minecraft.util.DevUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.util.valueproviders.IntProviders;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Generator for BoundingBox axis lengths when baking pieces, primarily used with {@link BoxDynamicJigsawElement}
 */
public sealed interface BoxSize permits SimpleBoxSize, ParentedBoxSize
{
	/**
	 * First tries to parse {@link SimpleBoxSize#CODEC} (i.e. an IntProvider),
	 * and then tries to parse {@link ParentedBoxSize#CODEC} if that fails (i.e. not an int and no "type" field)
	 */
	public static final Codec<BoxSize> CODEC = Codec.either(SimpleBoxSize.CODEC, ParentedBoxSize.CODEC)
		.xmap(
			either -> either.map(Function.identity(), Function.identity()),
			boxSize -> switch(boxSize) {
				case SimpleBoxSize simple -> Either.left(simple);
				case ParentedBoxSize parented -> Either.right(parented);
			});
	
	/**
	 * {@return int span (in blocks) that this box should have on the given axis}
	 * @param context DynamicJigsawBakeContext from jigsaw baking
	 * @param axis Axis of the box to get the box's span on
	 */
	public abstract int getSize(DynamicJigsawBakeContext context, Direction.Axis axis);
	
	/**
	 * BoxSize that provides a span width via an IntProvider
	 * @param size IntProvider for this box's span on some axis
	 */
	public static record SimpleBoxSize(IntProvider size) implements BoxSize
	{
		/// e.g.
		/// ```json
		/// {
		/// 	"x": 5, // simple int provider
		/// 	"y": { // typed int provider
		/// 		"type": "uniform",
		/// 		"min": 3,
		/// 		"max": 10 
		/// 	},
		/// 	"z": 5
		/// }
		/// ```
		public static final Codec<SimpleBoxSize> CODEC = IntProviders.POSITIVE_CODEC
			.xmap(SimpleBoxSize::new, SimpleBoxSize::size);

		@Override
		public int getSize(DynamicJigsawBakeContext context, Direction.Axis axis)
		{
			return this.size.sample(context.generationContext().random());
		}
	}
	
	/// BoxSize that may use the same span as the parent piece's bounding box.
	/// Not usable by pieces without parents.
	/// @param inherit ParentRetention indicating whether the parent span is always retained,
	/// or only if the jigsaw connection is along a particular axis
	/// @param fallback IntProvider to use for the span if the parent span is not retained
	/// @param offset IntProvider to add to the span if the parent span is retained
	/// @param min minimum width of the span in blocks
	/// @param max maximum width of the span in blocks
	public static record ParentedBoxSize(
		InheritSize inherit,
		Optional<IntProvider> fallback,
		IntProvider offset,
		int min,
		int max
	) implements BoxSize
	{
		/// ```json
		/// {
		/// 	"inherit": "always, // can also be "x", "y", or "z" to indicate size should only be retained if attached on that axis
		/// 	"fallback": 5, // optional, can be an IntProvider object; must be specified if parent_retention is not "always"
		/// 	"offset": 5, // optional offset to add or subtract if and only if parent retention is used (not applied if fallback is used)
		/// 	"min": 5, // optional IntProvider, defaults to 0 (returning a span of 0 results in the piece not being selected)
		/// 	"max": 5 // optional IntProvider
		/// }
		/// ```
		public static final Codec<ParentedBoxSize> CODEC = RecordCodecBuilder.<ParentedBoxSize>create(builder -> builder.group(
			InheritSize.CODEC.fieldOf("inherit").forGetter(ParentedBoxSize::inherit),
			IntProviders.POSITIVE_CODEC.optionalFieldOf("fallback").forGetter(ParentedBoxSize::fallback),
			IntProviders.CODEC.optionalFieldOf("offset", ConstantInt.ZERO).forGetter(ParentedBoxSize::offset),
			Codec.INT.optionalFieldOf("min", 0).forGetter(ParentedBoxSize::min),
			Codec.INT.optionalFieldOf("max", Integer.MAX_VALUE).forGetter(ParentedBoxSize::max)
		).apply(builder, ParentedBoxSize::new))
		.validate((ParentedBoxSize p) -> p.validate());
		
		private DataResult<ParentedBoxSize> validate()
		{
			if (min > max)
			{
				return DataResult.error(() -> String.format(
					"ParentedBoxSize.min %d must not be greater than ParentedBoxSize.max %d",
					this.min,
					max));
			}
			if (inherit != InheritSize.ALWAYS && !fallback.isPresent())
			{
				return DataResult.error(() -> "ParentedBoxSize must specify a fallback if parent_retention is not always");
			}
			return DataResult.success(this);
		}
		
		@Override
		public int getSize(DynamicJigsawBakeContext context, Direction.Axis axis)
		{
			RandomSource random = context.generationContext().random();
			@Nullable DynamicJigsawStructurePiece parentPiece = context.parentPiece();
			@Nullable JigsawConnectionToChild parentJigsaw = context.parent();
			if (parentPiece == null || parentJigsaw == null)
			{
	            DevUtil.logAndPauseIfInIde("Invalid ParentedBoxSize used without parent jigsaw piece: " + this);
	            return 0;
			}
			// if ParentRetention is present, check it
			// otherwise, always retain parent size
			// add the offset if and only if parent size was retained
			int span = this.inherit == InheritSize.ALWAYS
				|| this.inherit.axis() == parentJigsaw.orientation().front().getAxis()
				? this.getOffsetParentSpan(parentPiece, axis, random)
				: this.fallback.map(p -> p.sample(random)).orElseThrow(() -> new IllegalStateException("No fallback provided for non-retained ParentedBoxSize: " + this));
			// the throw is for java completeless, we shouldn't ever get in that state due to the validator above
			return Math.clamp(span, this.min, this.max);
		}
		
		private int getOffsetParentSpan(DynamicJigsawStructurePiece parentPiece, Direction.Axis axis, RandomSource random)
		{
			BoundingBox parentBox = parentPiece.getBoundingBox();
			int span = BoxBuddy.getSizeOnAxis(parentBox, axis);
			return span + this.offset.sample(random);
		}
	}
	
	/**
	 * Indicates whether a ParentedBoxSize should always retain the parent piece's span
	 * or only if the jigsaw connection is across some axis
	 */
	public static enum InheritSize implements StringRepresentable {
		/// Indicates a ParentedBoxSize should always inherit the parent's span on its axis
		ALWAYS(Direction.Axis.Y, "always"),
		/// Indicates a ParentedBoxSize should inherit the parent's span if the jigsaw is connected on the X axis
		X(Direction.Axis.X),
		/// Indicates a ParentedBoxSize should inherit the parent's span if the jigsaw is connected on the Y axis
		Y(Direction.Axis.Y),
		/// Indicates a ParentedBoxSize should inherit the parent's span if the jigsaw is connected on the Z axis
		Z(Direction.Axis.Z);
		
		/// "always", "x", "y", or "z"
		public static final Codec<InheritSize> CODEC = StringRepresentable.fromEnum(InheritSize::values);
		
		private final Direction.Axis axis;
		private final String name;
		
		private InheritSize(Direction.Axis axis, String name)
		{
			this.axis = axis;
			this.name = name;
		}
		
		private InheritSize(Direction.Axis axis)
		{
			this(axis, axis.getName());
		}
		
		/**
		 * {@return which axis the jigsaw connection must be across (the jigsaw orientation's front()).
		 * Not valid to call if this is ALWAYS}
		 */
		public Direction.Axis axis()
		{
			return this.axis;
		}

		@Override
		public String getSerializedName()
		{
			return this.name;
		}
	}
}
