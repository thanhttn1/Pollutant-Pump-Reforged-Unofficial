/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 *
 * Derived from "Pollutant Pump" by bright_spark (https://github.com/thebrightspark/PollutantPump), GPLv3.
 * Modified: ported from Kotlin/Forge 1.16.5 to Java 21/NeoForge 1.21.1 (2026-10-19).
 * Modified: horizontal branch arms added to the existing pipe block (2026-11-02, 1.1.0).
 * Modified: links to every neighbouring pipe when sneak-placed, empty-hand link toggle, hitbox of tube-only pipes (2026-11-03, 1.1.1).
 * Modified: placement only links while sneaking (2026-12-05, 1.1.2).
 * Modified: wrench/protection/tag support, hub hitbox, support shape, safe collapse (2026-12-19, 2.0.0).
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.block;

import org.jetbrains.annotations.Nullable;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import thanhttn1.pollutantpump.reforged.api.tag.PumpTags;
import thanhttn1.pollutantpump.reforged.core.config.PumpConfig;
import thanhttn1.pollutantpump.reforged.core.tower.BranchNetwork;
import thanhttn1.pollutantpump.reforged.core.tower.PipeTower;

public class PipeBlock extends Block {

    public enum PipeSize implements StringRepresentable {
        FULL("full"),
        HALF("half");

        private final String serializedName;

        PipeSize(String serializedName) {
            this.serializedName = serializedName;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }
    }

    public static final MapCodec<PipeBlock> CODEC = simpleCodec(PipeBlock::new);
    public static final EnumProperty<PipeSize> SIZE = EnumProperty.create("size", PipeSize.class);

    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;
    public static final BooleanProperty UP = BlockStateProperties.UP;
    public static final BooleanProperty DOWN = BlockStateProperties.DOWN;

    private static final VoxelShape SHAPE_FULL = Block.box(4.0, 0.0, 4.0, 12.0, 16.0, 12.0);
    private static final VoxelShape SHAPE_HALF = Block.box(4.0, 0.0, 4.0, 12.0, 8.0, 12.0);
    private static final VoxelShape SHAPE_HUB = Block.box(3.0, 3.0, 3.0, 13.0, 13.0, 13.0);

    private static final VoxelShape[] ARM_SHAPES = {
            Block.box(4.0, 4.0, 0.0, 12.0, 12.0, 4.0),
            Block.box(12.0, 4.0, 4.0, 16.0, 12.0, 12.0),
            Block.box(4.0, 4.0, 12.0, 12.0, 12.0, 16.0),
            Block.box(0.0, 4.0, 4.0, 4.0, 12.0, 12.0)
    };

    private static final VoxelShape[] ARM_LONG_SHAPES = {
            Block.box(4.0, 4.0, 0.0, 12.0, 12.0, 8.0),
            Block.box(8.0, 4.0, 4.0, 16.0, 12.0, 12.0),
            Block.box(4.0, 4.0, 8.0, 12.0, 12.0, 16.0),
            Block.box(0.0, 4.0, 4.0, 8.0, 12.0, 12.0)
    };

    private static final VoxelShape[] CORE_SHAPES = buildCoreShapes();
    private static final VoxelShape[] SHAPES = buildShapes();

    private static final ThreadLocal<Boolean> SUPPRESS_NOTIFICATIONS = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static VoxelShape[] buildCoreShapes() {
        VoxelShape[] shapes = new VoxelShape[16];
        for (int mask = 0; mask < 16; mask++) {
            VoxelShape shape = Shapes.empty();
            for (int dir = 0; dir < 4; dir++) {
                if ((mask & (1 << dir)) != 0) {
                    shape = Shapes.or(shape, ARM_LONG_SHAPES[dir]);
                }
            }
            // matches pipe_hub.json on the 9 corner/T/cross states (all multi-arm masks except N-S and E-W)
            if (Integer.bitCount(mask) >= 2 && mask != 0b0101 && mask != 0b1010) {
                shape = Shapes.or(shape, SHAPE_HUB);
            }
            shapes[mask] = shape.optimize();
        }
        return shapes;
    }

    private static VoxelShape[] buildShapes() {
        VoxelShape[] shapes = new VoxelShape[PipeSize.values().length * 16];
        for (PipeSize size : PipeSize.values()) {
            for (int mask = 0; mask < 16; mask++) {
                VoxelShape shape = size == PipeSize.FULL ? SHAPE_FULL : SHAPE_HALF;
                for (int dir = 0; dir < 4; dir++) {
                    if ((mask & (1 << dir)) != 0) {
                        shape = Shapes.or(shape, ARM_SHAPES[dir]);
                    }
                }
                shapes[size.ordinal() * 16 + mask] = shape.optimize();
            }
        }
        return shapes;
    }

    public static BooleanProperty armProperty(Direction direction) {
        return switch (direction) {
            case NORTH -> NORTH;
            case EAST -> EAST;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            default -> throw new IllegalArgumentException("Pipes only have horizontal arms: " + direction);
        };
    }

    private static int armMask(BlockState state) {
        int mask = 0;
        if (state.getValue(NORTH)) {
            mask |= 1;
        }
        if (state.getValue(EAST)) {
            mask |= 2;
        }
        if (state.getValue(SOUTH)) {
            mask |= 4;
        }
        if (state.getValue(WEST)) {
            mask |= 8;
        }
        return mask;
    }

    private static boolean hasAnyArm(BlockState state) {
        return armMask(state) != 0;
    }

    public PipeBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(SIZE, PipeSize.FULL)
                .setValue(NORTH, false).setValue(EAST, false).setValue(SOUTH, false).setValue(WEST, false)
                .setValue(UP, false).setValue(DOWN, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SIZE, NORTH, EAST, SOUTH, WEST, UP, DOWN);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int mask = armMask(state);
        if (mask != 0 && !state.getValue(UP) && !state.getValue(DOWN)) {
            return CORE_SHAPES[mask];
        }
        return SHAPES[state.getValue(SIZE).ordinal() * 16 + mask];
    }

    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        // reaches y=16 even on HALF tops so AdChimneys IPole canSupportCenter succeeds
        return SHAPE_FULL;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos clickedPos = context.getClickedPos();
        BlockState placed = defaultBlockState();
        Player player = context.getPlayer();
        boolean sneaking = player != null && player.isShiftKeyDown();

        if (sneaking && PumpConfig.isBranchPipesEnabledEffective(level.isClientSide)) {
            Direction clickedFace = context.getClickedFace();
            if (clickedFace.getAxis().isHorizontal()) {
                // link only to the clicked side so sneak-placing between two towers doesn't bridge both
                Direction against = clickedFace.getOpposite();
                if (PipeTower.isPipe(level.getBlockState(clickedPos.relative(against)))) {
                    placed = placed.setValue(armProperty(against), true);
                }
            } else {
                Direction bestSide = pickClosestAdjacentPipe(level, clickedPos, context.getClickLocation());
                if (bestSide != null) {
                    placed = placed.setValue(armProperty(bestSide), true);
                }
            }
        }
        return withResolvedSize(level, clickedPos, placed);
    }

    @Nullable
    private static Direction pickClosestAdjacentPipe(Level level, BlockPos pos, Vec3 clickLocation) {
        Direction best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (!PipeTower.isPipe(level.getBlockState(pos.relative(side)))) {
                continue;
            }
            double faceX = pos.getX() + 0.5 + side.getStepX() * 0.5;
            double faceZ = pos.getZ() + 0.5 + side.getStepZ() * 0.5;
            double dx = clickLocation.x - faceX;
            double dz = clickLocation.z - faceZ;
            double distSq = dx * dx + dz * dz;
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                best = side;
            }
        }
        return best;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (direction.getAxis() != Direction.Axis.Y) {
            BlockState withArm = withResolvedArm(state, direction, neighborState);
            return withArm == state ? state : withResolvedSize(level, pos, withArm);
        }
        BlockState below = direction == Direction.DOWN ? neighborState : level.getBlockState(pos.below());
        BlockState above = direction == Direction.UP ? neighborState : level.getBlockState(pos.above());
        return withResolvedSize(state, below, above);
    }

    private static BlockState withResolvedArm(BlockState state, Direction direction, BlockState neighborState) {
        BooleanProperty arm = armProperty(direction);
        boolean current = state.getValue(arm);
        boolean connected;
        if (neighborState.getBlock() instanceof PipeBlock) {
            connected = current || neighborState.getValue(armProperty(direction.getOpposite()));
        } else {
            connected = current && PipeTower.isPipe(neighborState);
        }
        return connected == current ? state : state.setValue(arm, connected);
    }

    private static BlockState withResolvedSize(BlockGetter level, BlockPos pos, BlockState state) {
        return withResolvedSize(state, level.getBlockState(pos.below()), level.getBlockState(pos.above()));
    }

    private static BlockState withResolvedSize(BlockState state, BlockState below, BlockState above) {
        boolean standsOnTower = PipeTower.isPipe(below) || below.getBlock() instanceof PumpBlock;
        boolean isTop = standsOnTower && !PipeTower.isPipe(above) && armMask(state) == 0;
        return state.setValue(SIZE, isTop ? PipeSize.HALF : PipeSize.FULL)
                .setValue(UP, PipeTower.isPipe(above))
                .setValue(DOWN, standsOnTower);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level.isClientSide || state.is(oldState.getBlock()) || SUPPRESS_NOTIFICATIONS.get()) {
            return;
        }
        PipeTower.notifyPumpBelow(level, pos);
        BranchNetwork.notifyPumps(level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!level.isClientSide && !state.is(newState.getBlock()) && !SUPPRESS_NOTIFICATIONS.get()) {
            PipeTower.notifyPumpBelow(level, pos);
            BranchNetwork.notifyPumpsAround(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hitResult) {
        if (!player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        return toggleArm(level, pos, state, hitResult.getDirection(), player)
                ? InteractionResult.sidedSuccess(level.isClientSide)
                : InteractionResult.PASS;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (stack.is(PumpTags.WRENCHES)) {
            boolean handled = player.isShiftKeyDown()
                    ? dismantlePipe(level, pos, state, player)
                    : toggleArm(level, pos, state, hitResult.getDirection(), player);
            return handled
                    ? ItemInteractionResult.sidedSuccess(level.isClientSide)
                    : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!stack.is(asItem())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        BlockPos topPipe = PipeTower.findTop(level, pos);
        BlockPos extensionPos = (topPipe == null ? pos : topPipe).above();
        if (!canExtendTowerAt(level, player, extensionPos)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }

        BlockSnapshot snapshot = BlockSnapshot.create(level.dimension(), level, extensionPos);
        BlockState placedAgainst = level.getBlockState(extensionPos.below());
        BlockState extension = withResolvedSize(level, extensionPos, defaultBlockState());
        if (!level.setBlock(extensionPos, extension, Block.UPDATE_ALL)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        BlockEvent.EntityPlaceEvent placeEvent = new BlockEvent.EntityPlaceEvent(snapshot, placedAgainst, player);
        if (NeoForge.EVENT_BUS.post(placeEvent).isCanceled()) {
            snapshot.restore(Block.UPDATE_ALL);
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        level.gameEvent(GameEvent.BLOCK_PLACE, extensionPos, GameEvent.Context.of(player, extension));
        playPlaceSound(level, extensionPos, state);
        if (extensionPos.distSqr(pos) > 16.0) {
            playPlaceSound(level, pos, state);
        }
        stack.consume(1, player);
        return ItemInteractionResult.CONSUME;
    }

    public static boolean toggleArm(Level level, BlockPos pos, BlockState state, Direction side, @Nullable Player player) {
        if (!(state.getBlock() instanceof PipeBlock)
                || !side.getAxis().isHorizontal()
                || !PumpConfig.isBranchPipesEnabledEffective(level.isClientSide)) {
            return false;
        }
        BlockPos otherPos = pos.relative(side);
        if (player != null && (!player.mayBuild() || !level.mayInteract(player, pos) || !level.mayInteract(player, otherPos))) {
            return false;
        }
        BlockState other = level.getBlockState(otherPos);
        if (!PipeTower.isPipe(other)) {
            return false;
        }
        if (level.isClientSide) {
            return true;
        }

        boolean otherIsPipeBlock = other.getBlock() instanceof PipeBlock;
        boolean currentlyLinked = state.getValue(armProperty(side))
                || (otherIsPipeBlock && other.getValue(armProperty(side.getOpposite())));
        boolean link = !currentlyLinked;

        BlockState newState = withResolvedSize(level, pos, state.setValue(armProperty(side), link));
        if (!level.setBlock(pos, newState, Block.UPDATE_ALL)) {
            return false;
        }
        if (otherIsPipeBlock) {
            BlockState liveOther = level.getBlockState(otherPos);
            if (!(liveOther.getBlock() instanceof PipeBlock)) {
                level.setBlock(pos, state, Block.UPDATE_ALL);
                return false;
            }
            BlockState newOther = withResolvedSize(level, otherPos, liveOther.setValue(armProperty(side.getOpposite()), link));
            // updateShape may have already mirrored link=true onto otherPos
            if (!newOther.equals(liveOther) && !level.setBlock(otherPos, newOther, Block.UPDATE_ALL)) {
                level.setBlock(pos, state, Block.UPDATE_ALL);
                return false;
            }
        }

        level.playSound(null, pos, link ? SoundEvents.IRON_TRAPDOOR_CLOSE : SoundEvents.IRON_TRAPDOOR_OPEN,
                SoundSource.BLOCKS, 0.5F, link ? 1.35F : 1.15F);
        level.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(player, newState));
        BranchNetwork.notifyPumps(level, pos);
        BranchNetwork.notifyPumps(level, otherPos);
        return true;
    }

    public static boolean dismantlePipe(Level level, BlockPos pos, BlockState state, Player player) {
        if (!(state.getBlock() instanceof PipeBlock)) {
            return false;
        }
        if (!player.mayBuild() || !level.mayInteract(player, pos)) {
            return false;
        }
        if (level.isClientSide) {
            return true;
        }
        BlockEvent.BreakEvent breakEvent = new BlockEvent.BreakEvent(level, pos, state, player);
        if (NeoForge.EVENT_BUS.post(breakEvent).isCanceled()) {
            return false;
        }
        if (!level.removeBlock(pos, false)) {
            return false;
        }
        if (!player.isCreative()) {
            popResource(level, pos, new ItemStack(state.getBlock()));
        }
        SoundType soundType = state.getSoundType();
        level.playSound(null, pos, soundType.getBreakSound(), SoundSource.BLOCKS,
                (soundType.getVolume() + 1.0F) / 2.0F, soundType.getPitch() * 0.8F);
        level.gameEvent(GameEvent.BLOCK_DESTROY, pos, GameEvent.Context.of(player, state));
        return true;
    }

    private static boolean canExtendTowerAt(Level level, Player player, BlockPos extensionPos) {
        return !level.isOutsideBuildHeight(extensionPos)
                && level.getBlockState(extensionPos).canBeReplaced()
                && player.mayBuild()
                && level.mayInteract(player, extensionPos);
    }

    private static void playPlaceSound(Level level, BlockPos pos, BlockState state) {
        SoundType soundType = state.getSoundType();
        level.playSound(null, pos, soundType.getPlaceSound(), SoundSource.BLOCKS,
                (soundType.getVolume() + 1.0F) / 2.0F, soundType.getPitch() * 0.8F);
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                                       boolean willHarvest, FluidState fluid) {
        if (!level.isClientSide) {
            removeTowerAbove(level, pos, player, willHarvest);
        }
        return super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid);
    }

    private void removeTowerAbove(Level level, BlockPos brokenPos, Player player, boolean willHarvest) {
        if (!willHarvest && !player.isCreative()) {
            return;
        }
        BlockPos.MutableBlockPos cursor = brokenPos.mutable().move(Direction.UP);
        int removedPipes = 0;
        int remainingSteps = level.getHeight();
        SUPPRESS_NOTIFICATIONS.set(Boolean.TRUE);
        try {
            while (remainingSteps-- > 0 && !level.isOutsideBuildHeight(cursor)) {
                BlockState cursorState = level.getBlockState(cursor);
                if (!cursorState.is(this) || hasAnyArm(cursorState)) {
                    break;
                }
                BlockPos immutableCursor = cursor.immutable();
                if (!player.mayBuild() || !level.mayInteract(player, immutableCursor)) {
                    break;
                }
                BlockEvent.BreakEvent breakEvent = new BlockEvent.BreakEvent(level, immutableCursor, cursorState, player);
                if (NeoForge.EVENT_BUS.post(breakEvent).isCanceled()) {
                    break;
                }
                level.destroyBlock(immutableCursor, false);
                removedPipes++;
                cursor.move(Direction.UP);
            }
        } finally {
            SUPPRESS_NOTIFICATIONS.set(Boolean.FALSE);
        }
        if (removedPipes > 0) {
            if (willHarvest && !player.isCreative()) {
                popPipes(level, brokenPos, removedPipes);
            }
            PipeTower.notifyPumpBelow(level, brokenPos);
            BranchNetwork.notifyPumpsAround(level, brokenPos);
            if (!level.isOutsideBuildHeight(cursor) && PipeTower.isPipe(level.getBlockState(cursor))) {
                BranchNetwork.notifyPumps(level, cursor.immutable());
            }
        }
    }

    private void popPipes(Level level, BlockPos pos, int pipeCount) {
        int maxStackSize = asItem().getDefaultMaxStackSize();
        for (int remaining = pipeCount; remaining > 0; remaining -= maxStackSize) {
            popResource(level, pos, new ItemStack(this, Math.min(remaining, maxStackSize)));
        }
    }
}
