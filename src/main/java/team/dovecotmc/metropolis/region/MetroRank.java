package team.dovecotmc.metropolis.region;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * One rank in the permission system: a name, a level and a command rule.
 *
 * <p>The level orders ranks against each other, so a city owner cannot act on an admin. The command
 * rule is a single list read two ways: in {@link Mode#BLACKLIST} the listed commands are the only
 * ones refused, in {@link Mode#WHITELIST} they are the only ones allowed. A fresh rank is a blacklist
 * with nothing in it, which allows everything.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public class MetroRank {
    /** Levels of the ranks that ship with the mod; a server may define its own between them. */
    public static final int LEVEL_VISITOR = 0;
    public static final int LEVEL_CITIZEN = 10;
    public static final int LEVEL_MANAGER = 50;
    public static final int LEVEL_ADMIN = 90;
    public static final int LEVEL_OWNER = 100;

    /** Rank ids follow the same shape as region ids so they are safe in lang keys and in HTML. */
    public static final int MAX_COMMANDS = 256;

    public enum Mode {
        BLACKLIST, WHITELIST;

        public static Mode of(String name) {
            return "WHITELIST".equalsIgnoreCase(name) ? WHITELIST : BLACKLIST;
        }
    }

    public final String id;
    public int level;
    public Mode mode = Mode.BLACKLIST;
    private final Set<String> commands = new LinkedHashSet<>();

    public MetroRank(String id, int level) {
        this.id = id;
        this.level = level;
    }

    /** Command names are stored bare and lower case: {@code /tp} and {@code tp} are the same rule. */
    public static String normaliseCommand(String command) {
        String text = command.trim().toLowerCase(Locale.ROOT);
        while (text.startsWith("/")) {
            text = text.substring(1);
        }
        int space = text.indexOf(' ');
        return space < 0 ? text : text.substring(0, space);
    }

    public Collection<String> commands() {
        return Collections.unmodifiableSet(commands);
    }

    /** @return true when the list actually changed. */
    public boolean addCommand(String command) {
        String name = normaliseCommand(command);
        return !name.isEmpty() && commands.size() < MAX_COMMANDS && commands.add(name);
    }

    public boolean removeCommand(String command) {
        return commands.remove(normaliseCommand(command));
    }

    public void clearCommands() {
        commands.clear();
    }

    /** Whether this rank may run the given command root. */
    public boolean allows(String commandRoot) {
        boolean listed = commands.contains(normaliseCommand(commandRoot));
        return mode == Mode.WHITELIST ? listed : !listed;
    }

    public static MetroRank load(String id, CompoundTag tag) {
        MetroRank rank = new MetroRank(id, tag.getInt("level"));
        rank.mode = Mode.of(tag.getString("mode"));
        ListTag list = tag.getList("commands", Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            rank.addCommand(list.getString(i));
        }
        return rank;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("level", level);
        tag.putString("mode", mode.name());
        ListTag list = new ListTag();
        commands.forEach(command -> list.add(StringTag.valueOf(command)));
        tag.put("commands", list);
        return tag;
    }
}
