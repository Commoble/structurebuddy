package net.commoble.structurebuddy.api;

import java.util.Locale;

import com.mojang.serialization.Codec;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool.Projection;

/**
 * Projection types used by DynamicJigsawStructures.
 * 
 * Similar to vanilla Projection except we want to differentiate between reset-ground-level and preserve-ground-level
 * when not using TERRAIN_MATCHING.
 * 
 * RIGID_RESET_GROUND_LEVEL is the default as preserves the behavior StructureBuddy had before 
 */
public enum ExtendedProjection implements StringRepresentable
{
	/**
	 * Acts like {@link Projection#RIGID} but resets ground level when beardifying (acting like vanilla non-jigsaw structures)
	 */
	RIGID_RESET_GROUND_LEVEL(Projection.RIGID, false),
	/**
	 * Acts like {@link Projection#RIGID} and preserves parent's ground level when beardifying (acting like vanilla jigsaw structures with RIGID pieces)
	 */
	RIGID(Projection.RIGID, true),
	/**
	 * Acts like {@link Projection#TERRAIN_MATCHING} and resets ground level when beardifying (acting like vanilla jigsaw structures with TERRAIN_MATCHING pieces)
	 */
	TERRAIN_MATCHING(Projection.TERRAIN_MATCHING, false);
	
	/// String-serializing codec, can be any of the enum names (lowercased)
	public static final Codec<ExtendedProjection> CODEC = StringRepresentable.fromEnum(ExtendedProjection::values);
	
	private final Projection projection;
	private final boolean preservesGroundLevel;
	
	private ExtendedProjection(Projection projection, boolean preservesGroundLevel)
	{
		this.projection = projection;
		this.preservesGroundLevel = preservesGroundLevel;
	}
	
	/**
	 * {@return Base projection type}
	 */
	public Projection projection()
	{
		return this.projection;
	}
	
	/**
	 * {@return If true, will try to keep ground level at the same level as its parent jigsaw piece}
	 */
	public boolean preservesGroundLevel()
	{
		return this.preservesGroundLevel;
	}

	@Override
	public String getSerializedName()
	{
		return this.name().toLowerCase(Locale.ROOT);
	}
}
