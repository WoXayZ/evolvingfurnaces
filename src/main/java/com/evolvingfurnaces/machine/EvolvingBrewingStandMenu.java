package com.evolvingfurnaces.machine;

import com.evolvingfurnaces.registry.EFMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.level.block.entity.BlockEntity;

public class EvolvingBrewingStandMenu extends BrewingStandMenu {

    private static final Identifier EMPTY_SLOT_FUEL = Identifier.withDefaultNamespace("container/slot/brewing_fuel");
    private static final Identifier EMPTY_SLOT_POTION = Identifier.withDefaultNamespace("container/slot/potion");

    private final EvolvingBrewingStandBlockEntity stand;
    private final ContainerData data;
    private final BlockPos blockPos;
    private final Inventory playerInventory;

    public EvolvingBrewingStandMenu(
            int containerId,
            Inventory inventory,
            EvolvingBrewingStandBlockEntity stand,
            ContainerData data
    ) {
        super(containerId, inventory, stand, data);
        this.menuType = EFMenus.BREWING_STAND.get();
        this.stand = stand;
        this.data = data;
        this.blockPos = stand.getBlockPos();
        this.playerInventory = inventory;
        install(new PotionSlot(stand, 0, 56, 51), 0);
        install(new PotionSlot(stand, 1, 79, 58), 1);
        install(new PotionSlot(stand, 2, 102, 51), 2);
        install(new IngredientSlot(stand, 3, 79, 17), 3);
        install(new FuelSlot(stand, 4, 17, 17), 4);
    }

    @Override
    public int getFuel() {
        return data.get(2);
    }

    @Override
    public int getBrewingTicks() {
        return data.get(0);
    }

    private void install(Slot slot, int index) {
        slot.index = index;
        slots.set(index, slot);
    }

    public EvolvingBrewingStandMenu(int containerId, Inventory inventory, net.minecraft.network.FriendlyByteBuf buffer) {
        this(containerId, inventory, buffer.readBlockPos());
    }

    public EvolvingBrewingStandMenu(int containerId, Inventory inventory, BlockPos pos) {
        this(containerId, inventory, resolve(inventory, pos), dataOf(inventory, pos));
    }

    public BlockPos blockPos() {
        return blockPos;
    }

    public int machineLevel() {
        return stand.machineLevel();
    }

    public int cooks() {
        return stand.cooks();
    }

    public int brewTime() {
        return data.get(0);
    }

    public int brewTimeTotal() {
        return Math.max(1, data.get(1));
    }

    public int fuel() {
        return data.get(2);
    }

    @Override
    public boolean stillValid(Player player) {
        return stand.stillValid(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index < 5) {
            boolean moved = index == 4 ? moveItemStackTo(stack, 5, 41, true) : moveToPlayer(stack);
            if (!moved) {
                return ItemStack.EMPTY;
            }
        } else if (stack.is(Items.BLAZE_POWDER)) {
            if (!moveItemStackTo(stack, 4, 5, false)) {
                return ItemStack.EMPTY;
            }
        } else if (isIngredient(stack)) {
            if (!moveIntoBatchSlots(stack, 3, 4)) {
                return ItemStack.EMPTY;
            }
        } else if (isPotion(stack)) {
            if (!moveIntoBatchSlots(stack, 0, 3)) {
                return ItemStack.EMPTY;
            }
        } else {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    private boolean moveToPlayer(ItemStack stack) {
        if (stack.getMaxStackSize() <= 1) {
            return moveUnstackedToPlayer(stack);
        }
        return moveItemStackTo(stack, 5, 41, true);
    }

    private boolean moveUnstackedToPlayer(ItemStack stack) {
        boolean moved = false;
        while (!stack.isEmpty()) {
            ItemStack one = stack.copyWithCount(1);
            if (!moveItemStackTo(one, 5, 41, true)) {
                break;
            }
            stack.shrink(1);
            moved = true;
        }
        return moved;
    }

    /**
     * Vanilla {@code moveItemStackTo} skips merging when {@code ItemStack.isStackable()} is false,
     * so potions and turtle helmets (max stack 1) never fill a brewing slot past 1 on shift-click.
     */
    private boolean moveIntoBatchSlots(ItemStack stack, int start, int end) {
        boolean moved = false;
        for (int i = start; i < end && !stack.isEmpty(); i++) {
            Slot slot = slots.get(i);
            ItemStack existing = slot.getItem();
            if (existing.isEmpty() || !ItemStack.isSameItemSameComponents(existing, stack) || !slot.mayPlace(stack)) {
                continue;
            }
            int space = slot.getMaxStackSize(stack) - existing.getCount();
            if (space <= 0) {
                continue;
            }
            int toMove = Math.min(space, stack.getCount());
            existing.grow(toMove);
            stack.shrink(toMove);
            slot.set(existing);
            moved = true;
        }
        for (int i = start; i < end && !stack.isEmpty(); i++) {
            Slot slot = slots.get(i);
            if (!slot.getItem().isEmpty() || !slot.mayPlace(stack)) {
                continue;
            }
            int toMove = Math.min(slot.getMaxStackSize(stack), stack.getCount());
            slot.setByPlayer(stack.split(toMove));
            moved = true;
        }
        return moved;
    }

    private boolean isIngredient(ItemStack stack) {
        return potionBrewing().isIngredient(stack);
    }

    private boolean isPotion(ItemStack stack) {
        return potionBrewing().isInput(stack);
    }

    private PotionBrewing potionBrewing() {
        return playerInventory.player.level().potionBrewing();
    }

    private static EvolvingBrewingStandBlockEntity resolve(Inventory inventory, BlockPos pos) {
        BlockEntity blockEntity = inventory.player.level().getBlockEntity(pos);
        if (blockEntity instanceof EvolvingBrewingStandBlockEntity machine) {
            return machine;
        }
        throw new IllegalStateException("Missing evolving brewing stand at " + pos);
    }

    private static ContainerData dataOf(Inventory inventory, BlockPos pos) {
        BlockEntity blockEntity = inventory.player.level().getBlockEntity(pos);
        if (blockEntity instanceof EvolvingBrewingStandBlockEntity machine) {
            return machine.dataAccess();
        }
        return new SimpleContainerData(EvolvingBrewingStandBlockEntity.DATA_COUNT);
    }

    private static final class PotionSlot extends Slot {
        private final EvolvingBrewingStandBlockEntity stand;

        private PotionSlot(EvolvingBrewingStandBlockEntity stand, int slot, int x, int y) {
            super(stand, slot, x, y);
            this.stand = stand;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return stand.canPlaceItem(getContainerSlot(), stack);
        }

        @Override
        public int getMaxStackSize() {
            return stand.batchSize();
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return stand.batchSize();
        }

        @Override
        public Identifier getNoItemIcon() {
            return EMPTY_SLOT_POTION;
        }
    }

    private static final class IngredientSlot extends Slot {
        private final EvolvingBrewingStandBlockEntity stand;

        private IngredientSlot(EvolvingBrewingStandBlockEntity stand, int slot, int x, int y) {
            super(stand, slot, x, y);
            this.stand = stand;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return stand.canPlaceItem(getContainerSlot(), stack);
        }

        @Override
        public int getMaxStackSize() {
            return Math.max(64, stand.batchSize());
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return Math.max(stack.getMaxStackSize(), stand.batchSize());
        }
    }

    private static final class FuelSlot extends Slot {
        private final EvolvingBrewingStandBlockEntity stand;

        private FuelSlot(EvolvingBrewingStandBlockEntity stand, int slot, int x, int y) {
            super(stand, slot, x, y);
            this.stand = stand;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return stack.is(Items.BLAZE_POWDER);
        }

        @Override
        public Identifier getNoItemIcon() {
            return EMPTY_SLOT_FUEL;
        }
    }
}
