package team.dovecotmc.metropolis.client.gui.immigration;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Client side view of the immigration snapshot the server sends.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public class ImmigrationData {
    public final Person self;
    public final boolean operator;
    public final int level;
    public final String defaultRank;
    public final List<String> manages = new ArrayList<>();
    public final List<String> regions = new ArrayList<>();
    public final List<Person> people = new ArrayList<>();
    public final List<Rank> ranks = new ArrayList<>();

    public ImmigrationData(CompoundTag tag) {
        this.self = new Person(tag.getCompound("self"));
        this.operator = tag.getBoolean("is_op");
        this.level = tag.getInt("level");
        this.defaultRank = tag.getString("default_rank");

        ListTag ranksTag = tag.getList("ranks", Tag.TAG_COMPOUND);
        for (int i = 0; i < ranksTag.size(); i++) {
            ranks.add(new Rank(ranksTag.getCompound(i)));
        }

        ListTag managesTag = tag.getList("manages", Tag.TAG_STRING);
        for (int i = 0; i < managesTag.size(); i++) {
            manages.add(managesTag.getString(i));
        }

        ListTag regionsTag = tag.getList("regions", Tag.TAG_STRING);
        for (int i = 0; i < regionsTag.size(); i++) {
            regions.add(regionsTag.getString(i));
        }

        ListTag peopleTag = tag.getList("people", Tag.TAG_COMPOUND);
        for (int i = 0; i < peopleTag.size(); i++) {
            people.add(new Person(peopleTag.getCompound(i)));
        }
    }

    /** True when this player may act on anyone at all. */
    public boolean canManage() {
        return operator || !manages.isEmpty();
    }

    /** The rank table is server wide, so only the highest operator level may edit it. */
    public boolean canManageRanks() {
        return operator;
    }

    /** One rank and its command rule, as sent by the server. */
    public static class Rank {
        public final String id;
        public final int level;
        public final String mode;
        public final List<String> commands = new ArrayList<>();

        public Rank(CompoundTag tag) {
            this.id = tag.getString("id");
            this.level = tag.getInt("level");
            this.mode = tag.getString("mode");

            ListTag list = tag.getList("commands", Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                commands.add(list.getString(i));
            }
        }
    }

    public static class Person {
        public final UUID uuid;
        public final String name;
        public final boolean online;
        public final String idNumber;
        public final int idGeneration;
        public final String startRegion;
        public final String region;
        public final long seconds;
        public final boolean canChangeStartRegion;
        public final String rank;
        public final int rankLevel;
        public final List<Ban> bans = new ArrayList<>();
        public final List<Record> records = new ArrayList<>();
        public final List<String> manages = new ArrayList<>();

        public Person(CompoundTag tag) {
            this.uuid = tag.hasUUID("uuid") ? tag.getUUID("uuid") : new UUID(0L, 0L);
            this.name = tag.getString("name");
            this.online = tag.getBoolean("online");
            this.idNumber = tag.getString("id_number");
            this.idGeneration = tag.getInt("id_generation");
            this.startRegion = tag.getString("start_region");
            this.region = tag.getString("region");
            this.seconds = tag.getLong("seconds");
            this.canChangeStartRegion = tag.getBoolean("can_change_start_region");
            this.rank = tag.getString("rank");
            this.rankLevel = tag.getInt("rank_level");

            ListTag bansTag = tag.getList("bans", Tag.TAG_COMPOUND);
            for (int i = 0; i < bansTag.size(); i++) {
                bans.add(new Ban(bansTag.getCompound(i)));
            }

            ListTag recordsTag = tag.getList("records", Tag.TAG_COMPOUND);
            for (int i = 0; i < recordsTag.size(); i++) {
                records.add(new Record(recordsTag.getCompound(i)));
            }

            ListTag managesTag = tag.getList("manages", Tag.TAG_STRING);
            for (int i = 0; i < managesTag.size(); i++) {
                manages.add(managesTag.getString(i));
            }
        }
    }

    public static class Ban {
        public final String region;
        public final String reason;
        public final String bannedBy;
        public final long start;
        public final long expiry;

        public Ban(CompoundTag tag) {
            this.region = tag.getString("region");
            this.reason = tag.getString("reason");
            this.bannedBy = tag.getString("banned_by");
            this.start = tag.getLong("start");
            this.expiry = tag.getLong("expiry");
        }
    }

    public static class Record {
        public final String type;
        public final String region;
        public final String reason;
        public final String actor;
        public final long time;
        public final long expiry;

        public Record(CompoundTag tag) {
            this.type = tag.getString("type");
            this.region = tag.getString("region");
            this.reason = tag.getString("reason");
            this.actor = tag.getString("actor");
            this.time = tag.getLong("time");
            this.expiry = tag.getLong("expiry");
        }
    }
}
