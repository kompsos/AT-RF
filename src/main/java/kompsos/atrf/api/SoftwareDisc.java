package kompsos.atrf.api;

import kompsos.atrf.block.Media;
import kompsos.atrf.block.PartItem;
import kompsos.atrf.vm.Medium;
import kompsos.atrf.vm.Part;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;
import java.util.Map;

/**
 * A disc with programs of another mod. It goes in the drive of any computer, which sees the files in /drives/cd and can't
 * change them. A file "disc.menu" with a line "Name|command" puts that command in the start menu while the disc is in the
 * drive, such as "Install Example|sh /drives/cd/install". What is installed adds itself to the menu with a file of the same
 * kind in /usr/share/menu.
 */
public class SoftwareDisc extends PartItem {
    private final Map<String, byte[]> files;

    /** The files by their names. There are no folders. */
    public SoftwareDisc(Properties properties, Map<String, byte[]> files) {
        super(Part.SOFTWARE_DISC, properties.stacksTo(1));
        this.files = Map.copyOf(files);
    }

    public final Map<String, byte[]> files() {
        return files;
    }

    /** What a computer finds on it. Only for the game thread. */
    public final Medium medium(MinecraftServer server) {
        return Media.software(server, this);
    }

    /** Shows the text "item.MOD.NAME.tooltip". */
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(getDescriptionId() + ".tooltip").withStyle(ChatFormatting.GRAY));
    }
}
