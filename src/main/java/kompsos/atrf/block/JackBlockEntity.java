package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.vm.Modem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;

/** A phone line that comes out of a wall. Every jack has a number, and all of them can reach each other. */
public final class JackBlockEntity extends BlockEntity {
    /** The lines in the loaded parts of the world. Server thread only. */
    private static final Map<String, JackBlockEntity> BOOK = new HashMap<>();

    private BlockPos computer;
    private String number = "";

    public JackBlockEntity(BlockPos pos, BlockState state) {
        super(AtRf.JACK_ENTITY.get(), pos, state);
    }

    /** The computer that is plugged in, or null. */
    public BlockPos computer() {
        return computer;
    }

    void setComputer(BlockPos pos) {
        computer = pos;
        setChanged();
    }

    public String number() {
        return number;
    }

    /** The modem on the line with a number, or null. */
    static Modem modem(String number) {
        final JackBlockEntity jack = BOOK.get(number);
        if (jack == null || jack.isRemoved() || jack.computer == null || !jack.level.isLoaded(jack.computer)) return null;
        return Spot.at(jack.level, jack.computer) instanceof ComputerBlockEntity computer && computer.hasCard(kompsos.atrf.vm.Part.Role.MODEM) ? computer.ports.modem : null;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level.isClientSide) return;
        final RandomSource random = RandomSource.create((worldPosition.asLong() + Spot.slot(worldPosition)) * 31 + level.dimension().location().hashCode());
        while (number.isEmpty() || BOOK.containsKey(number) && BOOK.get(number) != this && !BOOK.get(number).isRemoved()) {
            number = String.valueOf(2_000_000 + random.nextInt(8_000_000));
            setChanged();
        }
        BOOK.put(number, this);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        BOOK.remove(number, this);
    }

    @Override
    public void clearRemoved() {
        super.clearRemoved();
        if (level != null && !level.isClientSide && !number.isEmpty()) BOOK.put(number, this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("number", number);
        if (computer != null) Spot.put(tag, "computer", computer);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        number = tag.getString("number");
        computer = CabledBlockEntity.position(tag, "computer");
    }
}
