package com.faceless.registry;

import com.faceless.Faceless;
import com.faceless.world.ProxyCampStructure;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Structures (things /locate can find). */
public final class ModStructures {
    private ModStructures() {}

    public static final DeferredRegister<StructureType<?>> TYPES = DeferredRegister.create(Registries.STRUCTURE_TYPE, Faceless.MODID);
    public static final DeferredRegister<StructurePieceType> PIECES = DeferredRegister.create(Registries.STRUCTURE_PIECE, Faceless.MODID);

    public static final DeferredHolder<StructureType<?>, StructureType<ProxyCampStructure>> PROXY_CAMP =
            TYPES.register("proxy_camp", () -> () -> ProxyCampStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> PROXY_CAMP_PIECE =
            PIECES.register("proxy_camp", () -> (StructurePieceType) ProxyCampStructure.Piece::new);

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        PIECES.register(bus);
    }
}
